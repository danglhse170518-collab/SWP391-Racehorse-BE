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

    /** Hai gói với giá hiện tại và quyền lợi; cả hai đều đăng ký đua được, khác nhau ở số buổi tập mỗi tuần. */
    public com.rtms.dto.response.PackageCatalogResponse catalog() {
        int basicSessions = settings.basicMaxSessionsPerWeek();
        java.util.List<String> common = java.util.List.of("Ô chuồng riêng và Groom chăm sóc hằng ngày",
                "Khẩu phần do HLV đề xuất, bác sĩ duyệt", "Khám định kỳ và xử lý sự cố sức khoẻ", "Đăng ký thi đấu các giải đua");
        var basic = new com.rtms.dto.response.PackageCatalogResponse.PackageOption(ServicePackage.BASIC.name(),
                ServicePackage.BASIC.label(), settings.monthlyFee(ServicePackage.BASIC), basicSessions, true,
                concat(common, "Huấn luyện tối đa " + basicSessions + " buổi mỗi tuần"));
        var advanced = new com.rtms.dto.response.PackageCatalogResponse.PackageOption(ServicePackage.ADVANCED.name(),
                ServicePackage.ADVANCED.label(), settings.monthlyFee(ServicePackage.ADVANCED), null, true,
                concat(common, "Huấn luyện không giới hạn số buổi theo giáo án của HLV"));
        return new com.rtms.dto.response.PackageCatalogResponse(java.util.List.of(basic, advanced), settings.paymentDueDays());
    }

    /** Club Manager chỉnh giá và quy định gói; Gói nâng cao phải đắt hơn Gói cơ bản để hai gói phân biệt rõ. */
    @Transactional
    public com.rtms.dto.response.PackageCatalogResponse updateSettings(com.rtms.dto.request.UpdatePackageSettingsRequest req,
                                                                       AuthUser actor) {
        if (req.advancedMonthlyFee() <= req.basicMonthlyFee()) {
            throw ApiException.badRequest("Giá Gói nâng cao phải cao hơn Gói cơ bản.");
        }
        settings.save(PackageSettings.BASIC_FEE, req.basicMonthlyFee(), "Basic package monthly fee (VND)");
        settings.save(PackageSettings.ADVANCED_FEE, req.advancedMonthlyFee(), "Advanced package monthly fee (VND)");
        settings.save(PackageSettings.BASIC_SESSIONS, req.basicMaxSessionsPerWeek(), "Most training sessions a week for a Basic package horse");
        settings.save(PackageSettings.PAYMENT_DUE_DAYS, req.paymentDueDays(), "Days an owner has to choose a package and pay the first month");
        auditLogService.log(userRepository.getReferenceById(actor.id()), "PACKAGE_SETTINGS", "system_settings", null,
                "Cơ bản " + req.basicMonthlyFee() + "đ/tháng, tối đa " + req.basicMaxSessionsPerWeek() + " buổi/tuần; Nâng cao "
                        + req.advancedMonthlyFee() + "đ/tháng; hạn thanh toán " + req.paymentDueDays() + " ngày");
        return catalog();
    }

    private static java.util.List<String> concat(java.util.List<String> common, String extra) {
        var all = new java.util.ArrayList<>(common);
        all.add(extra);
        return all;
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
