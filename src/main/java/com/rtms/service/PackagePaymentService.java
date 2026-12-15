package com.rtms.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.PackageFeeResponse;
import com.rtms.dto.response.PackagePaymentResponse;
import com.rtms.entity.CostEntry;
import com.rtms.entity.PackagePayment;
import com.rtms.entity.enums.PackagePaymentStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.CostEntryRepository;
import com.rtms.repository.PackagePaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Chủ ngựa trả phí gói tháng bằng QR PayOS: tạo lệnh cho một khoản phí, PayOS báo về qua webhook (có kiểm chữ ký),
 * hoặc chủ ngựa bấm kiểm tra lại để hỏi thẳng PayOS. Đã trả thì báo chủ ngựa và Club Manager.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PackagePaymentService {

    private static final int LINK_MINUTES = 30;
    private static final String LINK_OWNER = "/owner/package-fees";

    private final CostEntryRepository costEntryRepository;
    private final PackagePaymentRepository paymentRepository;
    private final PayOsClient payOs;
    private final NotificationService notificationService;

    @Value("${FRONTEND_URL:http://localhost:3000}")
    private String frontendUrl;

    @Transactional(readOnly = true)
    public List<PackageFeeResponse> myFees(AuthUser owner) {
        return views(costEntryRepository.findBySourceTypeAndHorse_Owner_IdOrderByCostDateDescIdDesc(PackageService.SOURCE, owner.id()));
    }

    @Transactional(readOnly = true)
    public List<PackageFeeResponse> feesOfMonth(YearMonth month) {
        return views(costEntryRepository.findBySourceTypeAndCostDateOrderByIdAsc(PackageService.SOURCE, month.atEndOfMonth()));
    }

    /** Tạo (hoặc lấy lại) lệnh QR cho một khoản phí gói của chính chủ ngựa. */
    @Transactional
    public PackagePaymentResponse pay(Long costEntryId, AuthUser owner) {
        CostEntry fee = costEntryRepository.findById(costEntryId)
                .filter(c -> PackageService.SOURCE.equals(c.getSourceType()))
                .filter(c -> c.getHorse().getOwner() != null && c.getHorse().getOwner().getId().equals(owner.id()))
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy khoản phí gói."));
        if (paymentRepository.existsByCostEntry_IdAndStatus(costEntryId, PackagePaymentStatus.PAID)) {
            throw ApiException.conflict("Khoản phí này đã thanh toán.");
        }
        LocalDateTime now = LocalDateTime.now();
        for (PackagePayment p : paymentRepository.findByCostEntry_IdAndStatus(costEntryId, PackagePaymentStatus.PENDING)) {
            if (p.getExpiresAt().isAfter(now.plusMinutes(2))) return PackagePaymentResponse.from(p);
            p.setStatus(PackagePaymentStatus.EXPIRED);
        }
        long orderCode = nextOrderCode();
        LocalDateTime expires = now.plusMinutes(LINK_MINUTES);
        String base = frontendUrl.replaceAll("/+$", "") + LINK_OWNER;
        PayOsClient.Link link = payOs.createLink(orderCode, fee.getAmount().longValueExact(),
                "RTMS phi goi " + fee.getCostDate().getMonthValue() + "/" + fee.getCostDate().getYear(),
                base + "?payment=success", base + "?payment=cancel",
                expires.atZone(ZoneId.systemDefault()).toEpochSecond());
        PackagePayment p = paymentRepository.save(PackagePayment.builder().orderCode(orderCode).costEntry(fee)
                .horse(fee.getHorse()).owner(fee.getHorse().getOwner()).amount(fee.getAmount())
                .status(PackagePaymentStatus.PENDING).checkoutUrl(link.checkoutUrl()).qrCode(link.qrCode())
                .paymentLinkId(link.paymentLinkId()).createdAt(now).expiresAt(expires).build());
        return PackagePaymentResponse.from(p);
    }

    /** Webhook PayOS: sai chữ ký thì từ chối; mã đơn lạ (ví dụ lúc PayOS thử webhook) thì bỏ qua. */
    @Transactional
    public void webhook(JsonNode body) {
        JsonNode data = body == null ? null : body.get("data");
        if (!payOs.verifyWebhook(data, body == null ? null : body.path("signature").asText(null))) {
            throw ApiException.badRequest("Chữ ký PayOS không hợp lệ.");
        }
        long orderCode = data.path("orderCode").asLong();
        PackagePayment p = paymentRepository.findById(orderCode).orElse(null);
        if (p == null) {
            log.info("PayOS webhook for unknown order {}", orderCode);
            return;
        }
        boolean success = "00".equals(data.path("code").asText(body.path("code").asText()));
        if (success && data.path("amount").asLong() >= p.getAmount().longValueExact()) {
            markPaid(p, data.path("reference").asText(null));
        }
    }

    /** Hỏi thẳng PayOS trạng thái lệnh (dùng khi webhook chưa tới hoặc chưa cài). */
    @Transactional
    public PackagePaymentResponse sync(Long orderCode, AuthUser user) {
        PackagePayment p = paymentRepository.findById(orderCode)
                .filter(x -> user.role() != RoleCode.HORSE_OWNER || x.getOwner().getId().equals(user.id()))
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy lệnh thanh toán."));
        if (p.getStatus() == PackagePaymentStatus.PENDING) {
            PayOsClient.Status s = payOs.getStatus(orderCode);
            switch (s.status()) {
                case "PAID" -> {
                    if (s.amountPaid() >= p.getAmount().longValueExact()) markPaid(p, s.reference());
                }
                case "CANCELLED" -> p.setStatus(PackagePaymentStatus.CANCELLED);
                case "EXPIRED" -> p.setStatus(PackagePaymentStatus.EXPIRED);
                default -> { }
            }
        }
        return PackagePaymentResponse.from(p);
    }

    private void markPaid(PackagePayment p, String reference) {
        if (p.getStatus() == PackagePaymentStatus.PAID) return;
        if (paymentRepository.existsByCostEntry_IdAndStatus(p.getCostEntry().getId(), PackagePaymentStatus.PAID)) {
            log.warn("Fee {} already paid; order {} paid twice", p.getCostEntry().getId(), p.getOrderCode());
        }
        p.setStatus(PackagePaymentStatus.PAID);
        p.setPaidAt(LocalDateTime.now());
        p.getHorse().setPackageDueDate(null); // Đã trả tháng đầu: ngựa ở lại CLB.
        p.setReference(reference);
        String money = CareAccess.money(p.getAmount());
        notificationService.notify(p.getOwner(), "Đã nhận thanh toán phí gói",
                "Đã nhận " + money + " cho " + p.getCostEntry().getDescription() + " của ngựa " + p.getHorse().getName() + ".",
                LINK_OWNER);
        notificationService.notifyRole(RoleCode.CLUB_MANAGER, "Chủ ngựa đã thanh toán phí gói",
                p.getOwner().getFullName() + " đã trả " + money + " qua PayOS cho ngựa " + p.getHorse().getName() + ".",
                "/manager/package-fees");
    }

    private long nextOrderCode() {
        long code = System.currentTimeMillis();
        while (paymentRepository.existsById(code)) code++;
        return code;
    }

    private List<PackageFeeResponse> views(List<CostEntry> fees) {
        if (fees.isEmpty()) return List.of();
        Map<Long, List<PackagePayment>> byFee = paymentRepository
                .findByCostEntry_IdInOrderByCreatedAtDesc(fees.stream().map(CostEntry::getId).toList()).stream()
                .collect(Collectors.groupingBy(p -> p.getCostEntry().getId()));
        LocalDateTime now = LocalDateTime.now();
        return fees.stream().map(c -> {
            List<PackagePayment> ps = byFee.getOrDefault(c.getId(), List.of());
            PackagePayment paid = ps.stream().filter(p -> p.getStatus() == PackagePaymentStatus.PAID).findFirst().orElse(null);
            PackagePayment pending = paid != null ? null : ps.stream()
                    .filter(p -> p.getStatus() == PackagePaymentStatus.PENDING && p.getExpiresAt().isAfter(now))
                    .findFirst().orElse(null);
            var owner = c.getHorse().getOwner();
            return new PackageFeeResponse(c.getId(), c.getHorse().getId(), c.getHorse().getName(),
                    owner == null ? null : owner.getId(), owner == null ? null : owner.getFullName(),
                    c.getDescription(), c.getAmount(), c.getCostDate(), paid != null,
                    paid == null ? null : paid.getPaidAt(), paid == null ? null : paid.getReference(),
                    pending == null ? null : pending.getOrderCode(), pending == null ? null : pending.getCheckoutUrl());
        }).toList();
    }
}
