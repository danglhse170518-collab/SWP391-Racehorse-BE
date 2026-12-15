package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.entity.Horse;
import com.rtms.entity.User;
import com.rtms.entity.enums.CostCategory;
import com.rtms.entity.enums.ServicePackage;
import com.rtms.exception.ApiException;
import com.rtms.repository.CostEntryRepository;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/**
 * Gói dịch vụ trọn gói (Cơ bản / Nâng cao): đổi gói và ghi phí gói mỗi tháng cho từng ngựa,
 * tính theo số ngày ngựa ở trung tâm trong tháng (từ ngày nhập chuồng tới ngày rời, BR-55, BR-10).
 * Phí gói ghi thành chi phí loại "Phí huấn luyện" (sourceType PACKAGE_FEE) để Flow 06 đưa vào hoá đơn.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PackageService {

    static final String SOURCE = "PACKAGE_FEE";
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MM/yyyy");

    private final HorseRepository horseRepository;
    private final UserRepository userRepository;
    private final CostEntryRepository costEntryRepository;
    private final CostEntryService costEntryService;
    private final PackageSettings settings;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;

    @Transactional
    public Horse change(Long horseId, ServicePackage target, AuthUser actor) {
        Horse horse = horseRepository.findById(horseId).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        ServicePackage before = horse.effectivePackage();
        if (before == target && horse.getServicePackage() != null) {
            throw ApiException.conflict("Ngựa đang dùng " + target.label() + ".");
        }
        horse.setServicePackage(target);
        User manager = userRepository.getReferenceById(actor.id());
        auditLogService.log(manager, "HORSE_PACKAGE_CHANGE", "horses", horseId, before.label() + " -> " + target.label());
        if (horse.getOwner() != null) {
            notificationService.notify(horse.getOwner(), "Đổi gói dịch vụ",
                    "Ngựa " + horse.getName() + " chuyển sang " + target.label() + ".", "/horses/" + horseId);
        }
        return horse;
    }

    public record Charge(int horses, BigDecimal total) {}

    /** Ghi phí gói của một tháng; chạy lại không ghi trùng. Tháng không ở đủ thì tính theo số ngày. */
    @Transactional
    public Charge charge(YearMonth month) {
        LocalDate first = month.atDay(1);
        LocalDate last = month.atEndOfMonth();
        int count = 0;
        BigDecimal total = BigDecimal.ZERO;
        for (Horse h : horseRepository.findChargeableBetween(first, last)) {
            if (costEntryRepository.existsBySourceTypeAndSourceIdAndCostDate(SOURCE, h.getId(), last)) continue;
            LocalDate from = h.getAdmittedAt().isAfter(first) ? h.getAdmittedAt() : first;
            LocalDate to = h.getDepartedAt() != null && h.getDepartedAt().isBefore(last) ? h.getDepartedAt() : last;
            long days = ChronoUnit.DAYS.between(from, to) + 1;
            if (days <= 0) continue;
            ServicePackage p = h.effectivePackage();
            BigDecimal amount = settings.monthlyFee(p).multiply(BigDecimal.valueOf(days))
                    .divide(BigDecimal.valueOf(month.lengthOfMonth()), 0, RoundingMode.HALF_UP);
            costEntryService.record(h, CostCategory.TRAINING, amount, SOURCE, h.getId(),
                    p.label() + " tháng " + month.format(MONTH) + " (" + days + "/" + month.lengthOfMonth() + " ngày)", last);
            count++;
            total = total.add(amount);
        }
        log.info("Package fees for {}: {} horses, {} VND", month, count, total);
        return new Charge(count, total);
    }
}
