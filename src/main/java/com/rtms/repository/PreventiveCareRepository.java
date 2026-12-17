package com.rtms.repository;

import com.rtms.entity.PreventiveCare;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface PreventiveCareRepository extends JpaRepository<PreventiveCare, Long> {
    List<PreventiveCare> findByHorse_Vet_IdAndDueDateBetweenOrderByDueDateAscIdAsc(
            Long vetId, LocalDate from, LocalDate to);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from PreventiveCare c where c.id = :id")
    Optional<PreventiveCare> lockById(Long id);

    @Query("""
            select c from PreventiveCare c join fetch c.horse h
            where h.deleted = false and (:horseId is null or h.id = :horseId)
              and (:status is null or c.status = :status)
            order by c.dueDate, c.id
            """)
    List<PreventiveCare> calendar(Long horseId, PreventiveCare.Status status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select c from PreventiveCare c
            where c.status = :status
              and c.horse.deleted = false and c.remindedAt is null
              and ((c.dueDate = :week and c.weekRemindedAt is null) or c.dueDate <= :tomorrow)
            order by c.id
            """)
    List<PreventiveCare> lockDueReminders(PreventiveCare.Status status, LocalDate week, LocalDate tomorrow);
}
