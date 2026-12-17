package com.rtms.service;

import com.rtms.entity.TrainingPlanTemplate;
import com.rtms.entity.enums.TrainingPhase;
import com.rtms.repository.TrainingPlanTemplateRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Tạo 5 giáo án mẫu (Nền tảng, Tăng tải, Đỉnh cao, Giảm tải, Hồi phục) khi bảng còn trống (BR-12).
 * Bảng đã có dữ liệu thì không nạp lại (Head Trainer có thể đã đổi tên hoặc xóa mẫu); để riêng khỏi DataInitializer (file dùng chung) cho nhóm dễ review.
 */
@Slf4j
@Component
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

    static List<TrainingPlanTemplate> defaults() {
        return List.of(
                template(TrainingPhase.BASE, "Nền tảng", 1, 4, 800, 1600, 70, 30, 0),
                template(TrainingPhase.BUILD, "Tăng tải", 2, 5, 1200, 2400, 40, 40, 20),
                template(TrainingPhase.PEAK, "Đỉnh cao", 3, 5, 1200, 3000, 30, 40, 30),
                template(TrainingPhase.TAPER, "Giảm tải", 2, 3, 800, 1600, 60, 30, 10),
                template(TrainingPhase.RECOVERY, "Hồi phục", 0, 3, 200, 1200, 100, 0, 0));
    }

    private static TrainingPlanTemplate template(TrainingPhase phase, String name, int minAge, int perWeek,
                                                 int minDistance, int maxDistance, int light, int medium, int heavy) {
        return TrainingPlanTemplate.builder().phase(phase).name(name).minAgeYears(minAge).sessionsPerWeek(perWeek)
                .minDistanceM(minDistance).maxDistanceM(maxDistance).lightPct(light).mediumPct(medium).heavyPct(heavy)
                .active(true).systemDefault(true).build();
    }
}
