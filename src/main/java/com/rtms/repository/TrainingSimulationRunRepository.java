package com.rtms.repository;

import com.rtms.entity.TrainingSimulationRun;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TrainingSimulationRunRepository extends JpaRepository<TrainingSimulationRun, Long> {

    boolean existsBySession_Id(Long id);

    Optional<TrainingSimulationRun> findByRunId(UUID runId);

    Optional<TrainingSimulationRun> findFirstBySession_IdAndActiveSessionIdIsNotNull(Long sessionId);

    List<TrainingSimulationRun> findBySession_IdOrderByIdDesc(Long sessionId);

    /** Các lượt đã có ít nhất một điểm của ngựa, mới nhất theo ngày buổi tập, lọc ngày tùy chọn. */
    @Query(value = "select r from TrainingSimulationRun r join fetch r.session s join s.plan p "
            + "where p.horse.id = :horseId and r.lastSavedElapsedMs is not null "
            + "and (:from is null or s.sessionDate >= :from) and (:to is null or s.sessionDate <= :to) "
            + "order by s.sessionDate desc, r.id desc",
            countQuery = "select count(r) from TrainingSimulationRun r join r.session s join s.plan p "
                    + "where p.horse.id = :horseId and r.lastSavedElapsedMs is not null "
                    + "and (:from is null or s.sessionDate >= :from) and (:to is null or s.sessionDate <= :to)")
    Page<TrainingSimulationRun> findByHorse(@Param("horseId") Long horseId, @Param("from") LocalDate from,
                                            @Param("to") LocalDate to, Pageable pageable);
}
