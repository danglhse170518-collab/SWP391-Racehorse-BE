package com.rtms.service;

import com.rtms.entity.Horse;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Job 07:00 của Flow 02 (BR-60): báo Head Trainer phụ trách và Club Manager về ngựa Đủ điều kiện thiếu giáo án,
 * nhắc Head Trainer trước khi giáo án hết hạn. Mỗi người chỉ nhận một thông báo cùng tiêu đề mỗi ngày.
 */
@Service
@RequiredArgsConstructor
public class TrainingCoverageService {

    private static final String LINK_PLANS = "/training/plans";

    private final TrainingPlanService planService;
    private final TrainingSettings settings;
    private final TrainingNotifier notifier;
    private final UserRepository users;

    /** Kết quả một lần kiểm tra, dùng để ghi log và để test. */
    public record Result(int horsesWithoutPlan, int plansEndingSoon) {
    }

    @Transactional
    public Result check(LocalDate day) {
        return new Result(alertMissingPlans(day), remindPlansEnding(day));
    }

    /** Ngựa Đang ở trung tâm, Đủ điều kiện, không bị khoá, chưa có giáo án phủ hôm nay trong từ N ngày trở lên. */
    private int alertMissingPlans(LocalDate day) {
        List<User> managers = users.findByRole_CodeAndActiveTrue(RoleCode.CLUB_MANAGER);
        int alerted = 0;
        for (TrainingPlanService.Gap gap : planService.horsesWithoutPlan(day)) {
            Horse horse = gap.horse();
            LocalDate since = gap.lastCovered() != null ? gap.lastCovered() : sinceNeverHadAPlan(horse);
            if (since == null) continue;
            long days = ChronoUnit.DAYS.between(since, day);
            if (days < settings.missingPlanDays()) continue;

            String title = "Ngựa " + horse.getName() + " chưa có giáo án huấn luyện";
            String content = "Ngựa " + horse.getName() + " (" + horse.getCode() + ") đã " + days
                    + " ngày chưa có giáo án đang áp dụng. Vui lòng lập giáo án mới.";
            boolean sent = notifier.notifyOnce(horse.getTrainer(), title, content, LINK_PLANS, day.atStartOfDay());
            for (User manager : managers) {
                sent |= notifier.notifyOnce(manager, title, content, LINK_PLANS, day.atStartOfDay());
            }
            if (sent) alerted++;
        }
        return alerted;
    }

    /** Ngựa chưa từng có giáo án: tính từ ngày nhập chuồng, không có thì từ ngày tạo hồ sơ. */
    private static LocalDate sinceNeverHadAPlan(Horse horse) {
        if (horse.getAdmittedAt() != null) return horse.getAdmittedAt();
        return horse.getCreatedAt() == null ? null : horse.getCreatedAt().toLocalDate();
    }

    /** Tên giáo án (hoặc tên mẫu); giáo án không có giai đoạn nên không dùng phase. */
    private static String planLabel(TrainingPlan plan) {
        String name = plan.getName() != null && !plan.getName().isBlank() ? plan.getName()
                : plan.getTemplate() == null ? null : plan.getTemplate().getName();
        return name == null ? "" : " \"" + name + "\"";
    }

    private int remindPlansEnding(LocalDate day) {
        int reminded = 0;
        for (TrainingPlan plan : planService.activePlansEndingOn(day.plusDays(settings.renewReminderDays()))) {
            Horse horse = plan.getHorse();
            if (notifier.notifyOnce(plan.getTrainer(), "Giáo án của " + horse.getName() + " sắp hết hạn",
                    "Giáo án" + planLabel(plan) + " của ngựa " + horse.getName() + " kết thúc ngày "
                            + TrainingAccess.date(plan.getEndDate()) + ". Vui lòng chuẩn bị giáo án tiếp theo.",
                    LINK_PLANS, day.atStartOfDay())) {
                reminded++;
            }
        }
        return reminded;
    }
}
