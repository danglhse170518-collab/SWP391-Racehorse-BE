package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.PackageDueResponse;
import com.rtms.dto.response.PackagePaymentResponse;
import com.rtms.entity.CostEntry;
import com.rtms.entity.Horse;
import com.rtms.entity.PackagePayment;
import com.rtms.entity.enums.CostCategory;
import com.rtms.entity.enums.DepartureType;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.PackagePaymentStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.ServicePackage;
import com.rtms.exception.ApiException;
import com.rtms.repository.CostEntryRepository;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.PackagePaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Sau khi được nhận vào CLB, chủ ngựa chọn gói và thanh toán tháng đầu qua PayOS trong package.payment_due_days ngày.
 * Phí tháng đầu là giá trọn một tháng, ghi vào tháng nhận ngựa (job phí tháng không tính lại tháng đó).
 * Quá hạn chưa trả thì hệ thống hủy ngựa khỏi CLB (DepartureType.UNPAID) và xoá khoản tháng đầu chưa trả.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PackageDueService {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String LINK_OWNER = "/owner/package-fees";

    private final HorseRepository horses;
    private final CostEntryRepository costEntries;
    private final CostEntryService costEntryService;
    private final PackagePaymentRepository payments;
    private final PackagePaymentService paymentService;
    private final PackageBilling billing;
    private final PackageSettings settings;
    private final NotificationService notifications;
    private final HorseDepartureService departures;

    /**
     * Gọi khi ngựa vừa được nhận: đặt hạn thanh toán và báo chủ ngựa chọn gói. Tĩnh để AdmissionService không phụ thuộc
     * service này (tránh vòng phụ thuộc qua HorseDepartureService).
     */
    static void startOnAdmission(Horse horse, PackageSettings settings, NotificationService notifications) {
        LocalDate due = LocalDate.now().plusDays(settings.paymentDueDays());
        horse.setPackageDueDate(due);
        if (horse.getOwner() != null) {
            notifications.notify(horse.getOwner(), "Chọn gói và thanh toán tháng đầu",
                    "Ngựa " + horse.getName() + " đã được nhận. Vui lòng chọn gói và thanh toán tháng đầu trước hết ngày "
                            + due.format(DATE) + "; quá hạn ngựa sẽ bị hủy khỏi câu lạc bộ.", LINK_OWNER);
        }
    }

    @Transactional(readOnly = true)
    public List<PackageDueResponse> due(AuthUser owner) {
        return horses.findPackageDueOfOwner(owner.id()).stream().map(this::view).toList();
    }

    /** Chủ ngựa chọn (hoặc đổi) gói rồi nhận lệnh QR thanh toán tháng đầu. */
    @Transactional
    public PackagePaymentResponse choose(Long horseId, ServicePackage target, AuthUser owner) {
        Horse horse = horses.findForUpdate(horseId)
                .filter(h -> h.getOwner() != null && h.getOwner().getId().equals(owner.id()))
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        if (horse.getLifeStatus() != LifeStatus.ACTIVE || horse.getPackageDueDate() == null) {
            throw ApiException.conflict("Ngựa " + horse.getName() + " không có khoản tháng đầu cần thanh toán.");
        }
        if (LocalDate.now().isAfter(horse.getPackageDueDate())) {
            throw ApiException.conflict("Đã quá hạn thanh toán (" + horse.getPackageDueDate().format(DATE) + ").");
        }
        horse.setServicePackage(target);
        BigDecimal amount = settings.monthlyFee(target);
        String description = target.label() + " tháng đầu (nhận ngựa " + horse.getAdmittedAt().format(DATE) + ")";
        CostEntry fee = firstFee(horse);
        if (fee == null) {
            costEntryService.record(horse, CostCategory.TRAINING, amount, PackageService.SOURCE, horse.getId(),
                    description, firstFeeDate(horse));
            fee = firstFee(horse);
        } else if (fee.getAmount().compareTo(amount) != 0 || !description.equals(fee.getDescription())) {
            // Đổi gói: lệnh QR cũ mang số tiền cũ, cho hết hạn để tạo lệnh mới.
            for (PackagePayment p : payments.findByCostEntry_IdAndStatus(fee.getId(), PackagePaymentStatus.PENDING)) {
                billing.close(p, PackagePaymentStatus.EXPIRED);
            }
            billing.reprice(fee, amount, description);
        }
        return paymentService.pay(fee.getId(), owner);
    }

    /** Hủy khỏi CLB các ngựa quá hạn chưa thanh toán tháng đầu (job hằng ngày). */
    @Transactional
    public int cancelOverdue(LocalDate today) {
        int n = 0;
        for (Horse horse : horses.findPackageOverdue(today)) {
            CostEntry fee = firstFee(horse);
            if (fee != null) {
                var orders = payments.findByCostEntry_IdInOrderByCreatedAtDesc(List.of(fee.getId()));
                if (orders.stream().anyMatch(p -> p.getStatus() == PackagePaymentStatus.PAID)) continue;
                orders.stream().filter(p -> p.getStatus() == PackagePaymentStatus.PENDING)
                        .forEach(p -> billing.close(p, PackagePaymentStatus.EXPIRED));
                billing.withdraw(fee);
                payments.deleteAll(orders);
                costEntries.delete(fee);
            }
            String note = "Chưa chọn gói và thanh toán tháng đầu trước hết ngày " + horse.getPackageDueDate().format(DATE) + ".";
            horse.setPackageDueDate(null);
            departures.departBySystem(horse.getId(), DepartureType.UNPAID, note);
            notifications.notifyRole(RoleCode.CLUB_MANAGER, "Ngựa bị hủy do chưa thanh toán",
                    "Ngựa " + horse.getName() + " (" + horse.getCode() + ") bị hủy khỏi câu lạc bộ: " + note, "/manager/horses");
            n++;
        }
        if (n > 0) log.info("Canceled {} horses with unpaid first package month", n);
        return n;
    }

    private PackageDueResponse view(Horse h) {
        CostEntry fee = firstFee(h);
        PackagePaymentResponse payment = null;
        if (fee != null) {
            LocalDateTime now = LocalDateTime.now();
            payment = payments.findByCostEntry_IdAndStatus(fee.getId(), PackagePaymentStatus.PENDING).stream()
                    .filter(p -> p.getExpiresAt().isAfter(now)).findFirst().map(PackagePaymentResponse::from).orElse(null);
        }
        ServicePackage p = h.effectivePackage();
        return new PackageDueResponse(h.getId(), h.getCode(), h.getName(), p.name(), p.label(), h.getAdmittedAt(),
                h.getPackageDueDate(), Math.max(0, ChronoUnit.DAYS.between(LocalDate.now(), h.getPackageDueDate())),
                fee == null ? null : fee.getId(), fee == null ? null : fee.getAmount(), payment);
    }

    private static LocalDate firstFeeDate(Horse horse) {
        return YearMonth.from(horse.getAdmittedAt()).atEndOfMonth();
    }

    private CostEntry firstFee(Horse horse) {
        LocalDate date = firstFeeDate(horse);
        return costEntries.findBySourceTypeAndSourceId(PackageService.SOURCE, horse.getId()).stream()
                .filter(c -> date.equals(c.getCostDate())).findFirst().orElse(null);
    }
}
