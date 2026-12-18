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
    private final com.rtms.repository.TrainingSessionRepository sessionRepository;
    private final com.rtms.repository.TrainingPlanRepository planRepository;

    @Transactional
    public Horse change(Long horseId, ServicePackage target, AuthUser actor) {
        Horse horse = horseRepository.findById(horseId).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        ServicePackage before = horse.effectivePackage();
        if (before == target && horse.getServicePackage() != null) {
            throw ApiException.conflict("Ngựa đang dùng " + target.label() + ".");
        }
        if (target == ServicePackage.BASIC) requireNoIncompatiblePlans(horse);
        horse.setServicePackage(target);
        User manager = userRepository.getReferenceById(actor.id());
        auditLogService.log(manager, "HORSE_PACKAGE_CHANGE", "horses", horseId, before.label() + " -> " + target.label());
        if (horse.getOwner() != null) {
            notificationService.notify(horse.getOwner(), "Đổi gói dịch vụ",
                    "Ngựa " + horse.getName() + " chuyển sang " + target.label() + ".", "/horses/" + horseId);
        }
        return horse;
    }

    /**
     * Hạ xuống Cơ bản bị chặn (409 PACKAGE_PLAN_CONFLICT) khi ngựa còn giáo án đang áp dụng không hợp lệ với Cơ bản:
     * có buổi Nặng, vượt trần số buổi/tuần hoặc lập từ mẫu không phải Cơ bản. Kèm danh sách giáo án cần đóng hoặc sửa.
     */
    private void requireNoIncompatiblePlans(Horse horse) {
        LocalDate today = LocalDate.now();
        int cap = settings.basicMaxSessionsPerWeek();
        java.util.List<java.util.Map<String, Object>> conflicts = new java.util.ArrayList<>();
        for (var plan : planRepository.findByHorse_IdAndStatus(horse.getId(), com.rtms.entity.enums.PlanStatus.ACTIVE)) {
            if (plan.getEndDate().isBefore(today)) continue;
            java.util.List<String> reasons = new java.util.ArrayList<>();
            String param = PackageTrainingRules.basicViolation(plan.getSessionsPerWeek(), plan.getHeavyPct(), cap);
            if (param != null) reasons.add(param);
            var template = plan.getTemplate();
            if (template != null && template.getServicePackage() != ServicePackage.BASIC) {
                reasons.add("Lập từ giáo án mẫu \"" + template.getName() + "\" "
                        + (template.getServicePackage() == null ? "chưa chọn gói" : "thuộc " + template.getServicePackage().label()) + ".");
            }
            if (reasons.isEmpty()) continue;
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("planId", plan.getId());
            m.put("name", plan.getName());
            m.put("templateName", template == null ? null : template.getName());
            m.put("startDate", plan.getStartDate());
            m.put("endDate", plan.getEndDate());
            m.put("reasons", reasons);
            conflicts.add(m);
        }
        if (!conflicts.isEmpty()) {
            throw ApiException.conflict("PACKAGE_PLAN_CONFLICT", "Ngựa " + horse.getName() + " còn " + conflicts.size()
                    + " giáo án đang áp dụng không hợp lệ với Gói cơ bản. Hãy đóng hoặc sửa giáo án trước khi hạ gói.",
                    conflicts);
        }
    }

    /**
     * Khi hạ xuống gói cơ bản: các buổi cường độ Nặng đã xếp từ hôm nay không còn hợp lệ. Không tự huỷ;
     * trả lời cảnh báo để Club Manager hoặc HLV sửa cường độ hay huỷ buổi.
     */
    @Transactional(readOnly = true)
    public java.util.List<String> downgradeWarnings(Horse horse) {
        if (horse.effectivePackage() != ServicePackage.BASIC) return java.util.List.of();
        LocalDate today = LocalDate.now();
        long heavy = sessionRepository.findByPlan_Horse_IdAndStatus(horse.getId(), com.rtms.entity.enums.SessionStatus.PLANNED)
                .stream().filter(s -> !s.getSessionDate().isBefore(today))
                .filter(s -> s.getIntensity() == com.rtms.entity.enums.SessionIntensity.HEAVY).count();
        return heavy == 0 ? java.util.List.of() : java.util.List.of("Ngựa còn " + heavy
                + " buổi tập cường độ Nặng đã xếp; gói cơ bản chỉ tập Nhẹ hoặc Vừa, cần sửa cường độ hoặc huỷ các buổi này.");
    }

    /** Hai gói với giá hiện tại và quyền lợi; cả hai đều đăng ký đua được, khác nhau ở số buổi tập mỗi tuần. */
    public com.rtms.dto.response.PackageCatalogResponse catalog() {
        int basicSessions = settings.basicMaxSessionsPerWeek();
        int basicRaces = settings.basicMaxRacesPerMonth();
        int examGap = settings.basicRoutineExamGapDays();
        java.util.List<String> common = java.util.List.of("Ô chuồng riêng và Groom chăm sóc hằng ngày",
                "Khẩu phần do HLV đề xuất, bác sĩ duyệt", "Bác sĩ xử lý sự cố sức khoẻ",
                "Thức ăn, thuốc, phí khám và vật tư đã gồm trong phí gói", "Xem lịch, điểm và nhận xét buổi tập");
        var basic = new com.rtms.dto.response.PackageCatalogResponse.PackageOption(ServicePackage.BASIC.name(),
                ServicePackage.BASIC.label(), settings.monthlyFee(ServicePackage.BASIC), basicSessions, false, true, basicRaces,
                examGap, true, false, false, false,
                concat(common, "Huấn luyện tối đa " + basicSessions + " buổi mỗi tuần, cường độ Nhẹ hoặc Vừa",
                        "Đăng ký tối đa " + basicRaces + " giải đua mỗi tháng",
                        "Khám định kỳ tối đa 1 lần mỗi " + examGap + " ngày",
                        "Bác sĩ nhập sinh hiệu sau buổi tập cường độ Vừa"));
        var advanced = new com.rtms.dto.response.PackageCatalogResponse.PackageOption(ServicePackage.ADVANCED.name(),
                ServicePackage.ADVANCED.label(), settings.monthlyFee(ServicePackage.ADVANCED), null, true, true, null,
                null, true, true, true, true,
                concat(common, "Huấn luyện không giới hạn số buổi theo giáo án của HLV",
                        "Tập cả cường độ Nặng (tốc độ, chuẩn bị đua)", "Đăng ký giải đua không giới hạn",
                        "Khám định kỳ mọi đợt theo lịch của khu chuồng",
                        "Bác sĩ nhập sinh hiệu sau mọi buổi tập, vượt ngưỡng thì cảnh báo ngay",
                        "Xem video đánh giá buổi tập", "Báo cáo tuần: cự ly, điểm, sinh hiệu, cảnh báo, cân nặng"));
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
        if (req.basicRoutineExamGapDays() != null) {
            settings.save(PackageSettings.BASIC_EXAM_GAP, req.basicRoutineExamGapDays(), "Fewest days between routine exams of a Basic package horse");
        }
        if (req.basicMaxRacesPerMonth() != null) {
            settings.save(PackageSettings.BASIC_RACES, req.basicMaxRacesPerMonth(), "Most races a month for a Basic package horse");
        }
        auditLogService.log(userRepository.getReferenceById(actor.id()), "PACKAGE_SETTINGS", "system_settings", null,
                "Cơ bản " + req.basicMonthlyFee() + "đ/tháng, tối đa " + req.basicMaxSessionsPerWeek() + " buổi/tuần, "
                        + settings.basicMaxRacesPerMonth() + " giải/tháng; Nâng cao "
                        + req.advancedMonthlyFee() + "đ/tháng; hạn thanh toán " + req.paymentDueDays() + " ngày");
        return catalog();
    }

    private static java.util.List<String> concat(java.util.List<String> common, String... extra) {
        var all = new java.util.ArrayList<>(common);
        all.addAll(java.util.List.of(extra));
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
