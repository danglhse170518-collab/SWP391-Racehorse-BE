package com.rtms.repository;

import com.rtms.entity.RoutineExamPlan;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RoutineExamPlanRepository extends JpaRepository<RoutineExamPlan, Long> {
    Optional<RoutineExamPlan> findByArea_Id(Integer areaId);

    @EntityGraph(attributePaths = {"area", "shifts"})
    List<RoutineExamPlan> findAllByOrderByArea_Name();
}
