package com.rtms.repository;

import com.rtms.entity.InjuryCheckPlan;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDate;
import java.util.List;

public interface InjuryCheckPlanRepository extends JpaRepository<InjuryCheckPlan, Long> {
    List<InjuryCheckPlan> findByRecord_IdAndEffectiveFromLessThanEqualOrderByEffectiveFromDescIdDesc(
            Long recordId, LocalDate through);
}
