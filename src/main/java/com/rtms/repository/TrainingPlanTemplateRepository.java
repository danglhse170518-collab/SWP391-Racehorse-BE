package com.rtms.repository;

import com.rtms.entity.TrainingPlanTemplate;
import com.rtms.entity.enums.TrainingPhase;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TrainingPlanTemplateRepository extends JpaRepository<TrainingPlanTemplate, Integer> {

    List<TrainingPlanTemplate> findByActiveTrueOrderByIdAsc();

    List<TrainingPlanTemplate> findByActiveTrueAndServicePackageOrderByIdAsc(com.rtms.entity.enums.ServicePackage servicePackage);

    Optional<TrainingPlanTemplate> findByName(String name);

    long countByPhase(TrainingPhase phase);
}
