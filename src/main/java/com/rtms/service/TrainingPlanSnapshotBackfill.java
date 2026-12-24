package com.rtms.service;

import com.rtms.entity.TrainingPlan;
import com.rtms.repository.TrainingPlanRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Khi khởi động: giáo án cũ (tạo trước khi có snapshot) được điền bộ thông số từ mẫu nguồn đúng một lần.
 * Idempotent: chỉ điền cột đang null, không bao giờ ghi đè giá trị đã có.
 */
@Slf4j
@Component
@Profile("!shared-db")
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
@RequiredArgsConstructor
public class TrainingPlanSnapshotBackfill implements ApplicationRunner {

    private final TrainingPlanRepository plans;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int n = backfill();
        if (n > 0) log.info("Backfilled parameter snapshot for {} training plans", n);
    }

    /** @return số giáo án đã được điền. */
    @Transactional
    public int backfill() {
        List<TrainingPlan> missing = plans.findMissingSnapshot();
        missing.forEach(p -> p.copyParametersFrom(p.getTemplate(), true));
        return missing.size();
    }
}
