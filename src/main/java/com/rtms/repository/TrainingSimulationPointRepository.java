package com.rtms.repository;

import com.rtms.entity.TrainingSimulationPoint;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface TrainingSimulationPointRepository extends JpaRepository<TrainingSimulationPoint, Long> {

    List<TrainingSimulationPoint> findByRun_IdOrderByElapsedMsAsc(Long runId);

    List<TrainingSimulationPoint> findByRun_IdAndElapsedMsIn(Long runId, Collection<Long> elapsedMs);

    long countByRun_Id(Long runId);

    java.util.Optional<TrainingSimulationPoint> findFirstByRun_IdOrderByElapsedMsDesc(Long runId);
}
