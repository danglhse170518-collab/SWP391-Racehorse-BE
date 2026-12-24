package com.rtms.service;

import com.rtms.entity.TrainingPlanTemplate;
import com.rtms.entity.enums.ServicePackage;
import com.rtms.repository.TrainingPlanTemplateRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Tạo các giáo án mẫu cho hai gói (Cơ bản, Nâng cao; Nền tảng, Tăng tải, Đỉnh cao, Giảm tải, Hồi phục) khi bảng còn trống (BR-12).
 * Bảng đã có dữ liệu thì không nạp lại (Head Trainer có thể đã đổi tên hoặc xóa mẫu); để riêng khỏi DataInitializer (file dùng chung) cho nhóm dễ review.
 */
@Slf4j
@Component
@Profile("!shared-db")
@org.springframework.core.annotation.Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class TrainingTemplateSeeder implements ApplicationRunner {

    private final TrainingPlanTemplateRepository templates;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (templates.count() != 0) return;
        templates.saveAll(defaults());
        log.info("Seeded {} initial training plan templates", defaults().size());
    }

    /** Hai bộ mẫu: Cơ bản (chỉ Nhẹ/Vừa, tối đa 3 buổi/tuần) và Nâng cao. Tên có hậu tố gói vì tên là duy nhất. */
    static List<TrainingPlanTemplate> defaults() {
        return List.of(
                template(ServicePackage.BASIC, false, "Nền tảng - Cơ bản", 1, 3, 800, 1600, 70, 30, 0),
                template(ServicePackage.BASIC, false, "Tăng tải - Cơ bản", 2, 3, 1000, 2000, 50, 50, 0),
                template(ServicePackage.BASIC, false, "Giảm tải - Cơ bản", 2, 2, 800, 1600, 70, 30, 0),
                template(ServicePackage.BASIC, true, "Hồi phục - Cơ bản", 0, 3, 200, 1200, 100, 0, 0),
                template(ServicePackage.ADVANCED, false, "Nền tảng - Nâng cao", 1, 4, 800, 1600, 70, 30, 0),
                template(ServicePackage.ADVANCED, false, "Tăng tải - Nâng cao", 2, 5, 1200, 2400, 40, 40, 20),
                template(ServicePackage.ADVANCED, false, "Đỉnh cao - Nâng cao", 3, 5, 1200, 3000, 30, 40, 30),
                template(ServicePackage.ADVANCED, false, "Giảm tải - Nâng cao", 2, 3, 800, 1600, 60, 30, 10),
                template(ServicePackage.ADVANCED, true, "Hồi phục - Nâng cao", 0, 3, 200, 1200, 100, 0, 0));
    }

    private static TrainingPlanTemplate template(ServicePackage servicePackage, boolean recovery, String name, int minAge,
                                                 int perWeek, int minDistance, int maxDistance, int light, int medium,
                                                 int heavy) {
        return TrainingPlanTemplate.builder().servicePackage(servicePackage).recovery(recovery).name(name)
                .minAgeYears(minAge).sessionsPerWeek(perWeek).minDistanceM(minDistance).maxDistanceM(maxDistance)
                .lightPct(light).mediumPct(medium).heavyPct(heavy).active(true).systemDefault(true).build();
    }
}
