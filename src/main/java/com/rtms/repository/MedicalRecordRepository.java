package com.rtms.repository;

import com.rtms.entity.MedicalRecord;
import com.rtms.entity.enums.ExamType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface MedicalRecordRepository extends JpaRepository<MedicalRecord, Long> {
    @EntityGraph(attributePaths = "vet")
    Page<MedicalRecord> findByHorse_IdAndExamTypeOrderByExamDateDescIdDesc(
            Long horseId, ExamType type, Pageable pageable);

    @EntityGraph(attributePaths = "vet")
    Page<MedicalRecord> findByHorse_IdOrderByExamDateDescIdDesc(Long horseId, Pageable pageable);

    @EntityGraph(attributePaths = "vet")
    Page<MedicalRecord> findByHorse_IdAndWeightKgIsNotNullOrderByExamDateDescIdDesc(Long horseId, Pageable pageable);

    boolean existsByHorse_IdAndVet_IdAndExamType(Long horseId, Long vetId, ExamType examType);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from MedicalRecord m where m.id = :id")
    Optional<MedicalRecord> lockById(Long id);

    Optional<MedicalRecord> findFirstByHorse_IdAndExamTypeInOrderByExamDateDescIdDesc(
            Long horseId, java.util.Collection<ExamType> types);

    Optional<MedicalRecord> findFirstByHorse_IdOrderByExamDateDescIdDesc(Long horseId);

    boolean existsByRoutineStall_Area_IdAndRoutineScheduledFor(Integer areaId, LocalDate date);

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

    /** Ngày khám định kỳ gần nhất của ngựa trước một ngày (gói cơ bản chỉ khám lại sau đủ số ngày). */
    @Query("""
            select max(m.examDate) from MedicalRecord m where m.horse.id = :horseId
              and m.examType = com.rtms.entity.enums.ExamType.ROUTINE and m.examDate < :before""")
    java.time.LocalDateTime lastRoutineBefore(@org.springframework.data.repository.query.Param("horseId") Long horseId,
                                              @org.springframework.data.repository.query.Param("before") java.time.LocalDateTime before);
}
