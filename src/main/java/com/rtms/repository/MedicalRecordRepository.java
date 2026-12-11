package com.rtms.repository;

import com.rtms.entity.MedicalRecord;
import com.rtms.entity.enums.ExamType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;

public interface MedicalRecordRepository extends JpaRepository<MedicalRecord, Long> {
    @EntityGraph(attributePaths = "vet")
    Page<MedicalRecord> findByHorse_IdAndExamTypeOrderByExamDateDescIdDesc(
            Long horseId, ExamType type, Pageable pageable);

    @EntityGraph(attributePaths = "vet")
    Page<MedicalRecord> findByHorse_IdOrderByExamDateDescIdDesc(Long horseId, Pageable pageable);

    @EntityGraph(attributePaths = "vet")
    Page<MedicalRecord> findByHorse_IdAndWeightKgIsNotNullOrderByExamDateDescIdDesc(Long horseId, Pageable pageable);

    boolean existsByHorse_IdAndVet_IdAndExamType(Long horseId, Long vetId, ExamType examType);

    boolean existsByHorse_IdAndRoutineScheduledFor(Long horseId, LocalDate scheduledFor);

    @Query("""
            select m.horse.id as horseId, m.routineScheduledFor as scheduledFor, m.id as examId
            from MedicalRecord m where m.routineScheduledFor in :dates
            """)
    List<ScheduledResult> findScheduledResults(List<LocalDate> dates);

    interface ScheduledResult {
        Long getHorseId();
        LocalDate getScheduledFor();
        Long getExamId();
    }
}
