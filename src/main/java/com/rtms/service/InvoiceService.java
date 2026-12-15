package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.InvoiceResponse;
import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.repository.CostEntryRepository;
import com.rtms.repository.InvoiceRepository;
import com.rtms.repository.UserRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Hoá đơn tháng (Flow 06, BR-47..BR-50), trọn gói: mỗi chủ ngựa một hoá đơn gồm phí gói và phí đăng ký đua
 * chưa vào hoá đơn nào (CostCategory.billedUnderPackage). Club Manager xem, điều chỉnh, phát hành; ghi nhận tiền
 * mặt / chuyển khoản; quá hạn thì nhắc sau 3 và 7 ngày, quá 30 ngày thì chặn đăng ký đua (OverdueInvoiceCheck).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InvoiceService {

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MM/yyyy");
    private static final String LINK_OWNER = "/owner/invoices/";
    private static final String LINK_MANAGER = "/manager/invoices/";
    private static final Set<InvoiceStatus> UNPAID = EnumSet.of(InvoiceStatus.ISSUED, InvoiceStatus.PARTLY_PAID);

    private final InvoiceRepository invoiceRepository;
    private final CostEntryRepository costEntryRepository;
    private final UserRepository userRepository;
    private final PackageSettings settings;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;

    public record Generation(int invoices, BigDecimal total) {}

    /** Ngày 1 hằng tháng: tạo hoá đơn nháp cho mọi khoản tính tiền chưa vào hoá đơn, tới hết tháng đó. */
    @Transactional
    public Generation generate(YearMonth month) {
        List<CostCategory> billable = Arrays.stream(CostCategory.values()).filter(CostCategory::billedUnderPackage).toList();
        Map<User, List<CostEntry>> byOwner = new LinkedHashMap<>();
        for (CostEntry c : costEntryRepository.findUnbilled(month.atEndOfMonth(), billable)) {
            if (c.getHorse().getOwner() != null) byOwner.computeIfAbsent(c.getHorse().getOwner(), o -> new ArrayList<>()).add(c);
        }
        String period = month.toString();
        int created = 0;
        BigDecimal total = BigDecimal.ZERO;
        for (var e : byOwner.entrySet()) {
            User owner = e.getKey();
            if (invoiceRepository.existsByOwner_IdAndPeriodMonth(owner.getId(), period)) continue;
            Invoice inv = Invoice.builder().invoiceNo("INV-" + period.replace("-", "") + "-" + owner.getId())
                    .owner(owner).periodMonth(period).totalAmount(BigDecimal.ZERO).status(InvoiceStatus.DRAFT)
                    .dueDate(month.atEndOfMonth().plusDays(settings.invoiceDueDays())).build();
            for (CostEntry c : e.getValue()) {
                inv.getLines().add(InvoiceLine.builder().invoice(inv).horse(c.getHorse())
                        .lineType(InvoiceLineType.valueOf(c.getCategory().name())).description(c.getDescription())
                        .amount(c.getAmount()).build());
            }
            inv.setTotalAmount(sum(inv));
            invoiceRepository.saveAndFlush(inv);
            for (int i = 0; i < e.getValue().size(); i++) e.getValue().get(i).setInvoiceLineId(inv.getLines().get(i).getId());
            created++;
            total = total.add(inv.getTotalAmount());
        }
        if (created > 0) {
            notificationService.notifyRole(RoleCode.CLUB_MANAGER, "Hoá đơn nháp tháng " + month.format(MONTH),
                    "Đã tạo " + created + " hoá đơn nháp. Vui lòng kiểm tra và phát hành.", LINK_MANAGER);
        }
        log.info("Generated {} draft invoices for {}", created, month);
        return new Generation(created, total);
    }

    @Transactional
    public InvoiceResponse addAdjustment(Long id, BigDecimal amount, String reason, AuthUser actor) {
        Invoice inv = load(id);
        if (inv.getStatus() != InvoiceStatus.DRAFT) throw ApiException.conflict("Chỉ điều chỉnh được hoá đơn nháp.");
        if (amount.signum() == 0) throw ApiException.badRequest("Số tiền điều chỉnh phải khác 0.");
        inv.getLines().add(InvoiceLine.builder().invoice(inv).lineType(InvoiceLineType.ADJUSTMENT)
                .description("Điều chỉnh").amount(amount).adjustmentReason(reason.trim()).build());
        BigDecimal total = sum(inv);
        if (total.signum() < 0) throw ApiException.badRequest("Tổng hoá đơn sau điều chỉnh không được âm.");
        inv.setTotalAmount(total);
        auditLogService.log(user(actor), "INVOICE_ADJUST", "invoices", id, amount + " đ: " + reason.trim());
        return InvoiceResponse.from(inv, true);
    }

    /** Phát hành: hạn trả = hôm nay + invoice.due_days; báo chủ ngựa (kèm email). */
    @Transactional
    public InvoiceResponse issue(Long id, AuthUser actor) {
        Invoice inv = load(id);
        if (inv.getStatus() != InvoiceStatus.DRAFT) throw ApiException.conflict("Hoá đơn đã được phát hành.");
        inv.setIssuedBy(user(actor));
        inv.setIssuedAt(LocalDateTime.now());
        inv.setDueDate(LocalDate.now().plusDays(settings.invoiceDueDays()));
        inv.setStatus(inv.getTotalAmount().signum() == 0 ? InvoiceStatus.PAID : InvoiceStatus.ISSUED);
        auditLogService.log(inv.getIssuedBy(), "INVOICE_ISSUE", "invoices", id, inv.getInvoiceNo() + " - " + inv.getTotalAmount() + " đ");
        notificationService.notify(inv.getOwner(), "Hoá đơn tháng " + period(inv),
                "Hoá đơn " + inv.getInvoiceNo() + ": " + CareAccess.money(inv.getTotalAmount()) + ", hạn trả "
                        + CareAccess.date(inv.getDueDate()) + ".", LINK_OWNER + id);
        return InvoiceResponse.from(inv, true);
    }

    /** Ghi nhận tiền mặt / chuyển khoản; trả đủ thì Đã thanh toán (gỡ chặn đăng ký đua ngay, BR-50). */
    @Transactional
    public InvoiceResponse recordPayment(Long id, BigDecimal amount, PaymentMethod method, String reference, AuthUser actor) {
        Invoice inv = load(id);
        if (!UNPAID.contains(inv.getStatus()) && inv.getStatus() != InvoiceStatus.OVERDUE) {
            throw ApiException.conflict("Hoá đơn đang " + inv.getStatus().label().toLowerCase() + ", không ghi nhận tiền được.");
        }
        if (amount.compareTo(inv.remaining()) > 0) {
            throw ApiException.badRequest("Số tiền vượt quá số còn phải trả (" + CareAccess.money(inv.remaining()) + ").");
        }
        User by = user(actor);
        inv.getPayments().add(Payment.builder().invoice(inv).amount(amount).method(method)
                .reference(reference == null || reference.isBlank() ? null : reference.trim())
                .recordedBy(by).paidAt(LocalDateTime.now()).build());
        inv.setPaidAmount(inv.getPaidAmount().add(amount));
        if (inv.remaining().signum() == 0) {
            inv.setStatus(InvoiceStatus.PAID);
            notificationService.notify(inv.getOwner(), "Hoá đơn đã thanh toán",
                    "Đã nhận đủ " + CareAccess.money(inv.getTotalAmount()) + " cho hoá đơn " + inv.getInvoiceNo() + ".", LINK_OWNER + id);
        } else if (inv.getStatus() != InvoiceStatus.OVERDUE) {
            inv.setStatus(InvoiceStatus.PARTLY_PAID);
        }
        auditLogService.log(by, "INVOICE_PAYMENT", "invoices", id, method + " " + amount + " đ");
        return InvoiceResponse.from(inv, true);
    }

    public record OverdueCheck(int newlyOverdue, int reminders) {}

    /** Hằng ngày: hoá đơn quá hạn chuyển Quá hạn và báo Club Manager; nhắc chủ ngựa sau 3 và 7 ngày (BR-50). */
    @Transactional
    public OverdueCheck checkOverdue(LocalDate today) {
        int overdue = 0, reminders = 0;
        for (Invoice inv : invoiceRepository.findByStatusInAndDueDateBefore(
                EnumSet.of(InvoiceStatus.ISSUED, InvoiceStatus.PARTLY_PAID, InvoiceStatus.OVERDUE), today)) {
            if (inv.getStatus() != InvoiceStatus.OVERDUE) {
                inv.setStatus(InvoiceStatus.OVERDUE);
                overdue++;
                notificationService.notifyRole(RoleCode.CLUB_MANAGER, "Hoá đơn quá hạn: " + inv.getInvoiceNo(),
                        inv.getOwner().getFullName() + " còn nợ " + CareAccess.money(inv.remaining()) + ".", LINK_MANAGER + inv.getId());
            }
            long days = ChronoUnit.DAYS.between(inv.getDueDate(), today);
            int done = inv.getLastReminderDay() == null ? 0 : inv.getLastReminderDay();
            int step = days >= 7 ? 7 : days >= 3 ? 3 : 0;
            if (step > done) {
                inv.setLastReminderDay(step);
                reminders++;
                notificationService.notify(inv.getOwner(), "Hoá đơn quá hạn " + step + " ngày",
                        "Hoá đơn " + inv.getInvoiceNo() + " còn " + CareAccess.money(inv.remaining())
                                + ", hạn trả " + CareAccess.date(inv.getDueDate()) + ". Vui lòng thanh toán.", LINK_OWNER + inv.getId());
            }
        }
        return new OverdueCheck(overdue, reminders);
    }

    @Transactional(readOnly = true)
    public PageResponse<InvoiceResponse> search(InvoiceStatus status, String period, int page, int size) {
        return PageResponse.of(invoiceRepository.search(status, period, PageRequest.of(Math.max(page, 0),
                Math.min(Math.max(size, 1), 100))), i -> InvoiceResponse.from(i, false));
    }

    /** Chủ ngựa chỉ thấy hoá đơn đã phát hành của mình. */
    @Transactional(readOnly = true)
    public List<InvoiceResponse> mine(AuthUser owner) {
        return invoiceRepository.findByOwner_IdAndStatusNotOrderByIdDesc(owner.id(), InvoiceStatus.DRAFT).stream()
                .map(i -> InvoiceResponse.from(i, false)).toList();
    }

    @Transactional(readOnly = true)
    public InvoiceResponse get(Long id, AuthUser user) {
        Invoice inv = load(id);
        if (user.role() == RoleCode.HORSE_OWNER
                && (!inv.getOwner().getId().equals(user.id()) || inv.getStatus() == InvoiceStatus.DRAFT)) {
            throw ApiException.notFound("Không tìm thấy hoá đơn.");
        }
        return InvoiceResponse.from(inv, true);
    }

    private Invoice load(Long id) {
        return invoiceRepository.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy hoá đơn."));
    }

    private User user(AuthUser u) {
        return userRepository.findById(u.id()).orElseThrow();
    }

    private static BigDecimal sum(Invoice inv) {
        return inv.getLines().stream().map(InvoiceLine::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static String period(Invoice inv) {
        return YearMonth.parse(inv.getPeriodMonth()).format(MONTH);
    }
}
