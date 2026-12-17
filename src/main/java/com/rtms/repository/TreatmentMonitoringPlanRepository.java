package com.rtms.repository;

import com.rtms.entity.TreatmentMonitoringPlan;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface TreatmentMonitoringPlanRepository extends JpaRepository<TreatmentMonitoringPlan, Long> {
    Optional<TreatmentMonitoringPlan> findByRecord_Id(Long recordId);
}
