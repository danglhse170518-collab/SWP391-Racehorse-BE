package com.rtms.repository;

import com.rtms.entity.CareTask;
import com.rtms.entity.enums.CareTaskStatus;
import com.rtms.entity.enums.CareTaskType;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

public interface CareTaskRepository extends JpaRepository<CareTask, Long> {
    List<CareTask> findByTaskDateBetween(LocalDate start, LocalDate end);


    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from CareTask t where t.id = :id")
    Optional<CareTask> findForUpdate(@Param("id") Long id);

    /** Việc cho ăn chưa làm trong ngày của ngựa; khoá dòng để không đụng lúc Groom đang xác nhận. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select t from CareTask t where t.horse.id = :horseId and t.taskDate = :date
              and t.taskType = com.rtms.entity.enums.CareTaskType.FEEDING
              and t.status = com.rtms.entity.enums.CareTaskStatus.PENDING""")
    List<CareTask> findPendingMealsForUpdate(@Param("horseId") Long horseId, @Param("date") LocalDate date);

    List<CareTask> findByTaskDate(LocalDate date);

    List<CareTask> findByHorse_IdAndPrescriptionIdOrderByTaskDateAscDueTimeAsc(Long horseId, Long prescriptionId);

    boolean existsByTaskDate(LocalDate date);

    @Query("""
            select t from CareTask t join fetch t.horse h left join fetch h.stall left join fetch t.groom
            where t.taskDate = :date and (:groomId is null or t.groom.id = :groomId)
              and (:status is null or t.status = :status)
            order by t.dueTime, h.name, t.id""")
    List<CareTask> findOfDay(@Param("date") LocalDate date, @Param("groomId") Long groomId,
                             @Param("status") CareTaskStatus status);

    /** Việc chưa làm, đã quá giờ (đã trừ số phút cho phép) và chưa được nhắc. */
    @Query("""
            select t from CareTask t join fetch t.horse left join fetch t.groom
            where t.status = com.rtms.entity.enums.CareTaskStatus.PENDING and t.remindedAt is null
              and (t.taskDate < :today or (t.taskDate = :today and t.dueTime is not null and t.dueTime <= :limit))""")
    List<CareTask> findOverdueNotReminded(@Param("today") LocalDate today, @Param("limit") LocalTime limit);

    List<CareTask> findByStatusAndTaskDateLessThanEqual(CareTaskStatus status, LocalDate date);

    List<CareTask> findByStatusAndTaskDateLessThan(CareTaskStatus status, LocalDate date);

    /** Các bữa cho ăn đã làm gần nhất của ngựa, mới nhất trước (kiểm tra ăn ít, BR-45). */
    @Query("""
            select t from CareTask t where t.horse.id = :horseId and t.taskType = :type and t.status = com.rtms.entity.enums.CareTaskStatus.DONE
            order by t.taskDate desc, t.dueTime desc, t.id desc""")
    List<CareTask> findLatestDone(@Param("horseId") Long horseId, @Param("type") CareTaskType type, Pageable pageable);

    @Query(value = """
            select t from CareTask t left join fetch t.groom
            where t.horse.id = :horseId and t.taskDate between :from and :to
            order by t.taskDate desc, t.dueTime desc, t.id desc""",
            countQuery = "select count(t) from CareTask t where t.horse.id = :horseId and t.taskDate between :from and :to")
    Page<CareTask> findLog(@Param("horseId") Long horseId, @Param("from") LocalDate from, @Param("to") LocalDate to,
                           Pageable pageable);

    List<CareTask> findByHorse_IdAndStatusAndTaskDateGreaterThanEqual(Long horseId, CareTaskStatus status, LocalDate date);

    List<CareTask> findByGroom_IdAndStatusAndTaskDateGreaterThanEqual(Long groomId, CareTaskStatus status, LocalDate date);
}
