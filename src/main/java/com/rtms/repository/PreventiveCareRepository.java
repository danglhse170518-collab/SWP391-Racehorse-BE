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

    interface PendingSummary {
        Long getHorseId();
        int getScheduledCount();
        int getOverdueCount();
        LocalDate getNextDueDate();
    }

    @Query("""
            select c.horse.id as horseId, count(c) as scheduledCount, min(c.dueDate) as nextDueDate,
                   sum(case when c.dueDate < :today then 1 else 0 end) as overdueCount
            from PreventiveCare c
            where c.status = :status
            group by c.horse.id
            """)
    List<PendingSummary> summarizeByHorse(PreventiveCare.Status status, LocalDate today);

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
