package com.rtms.repository;

import com.rtms.entity.TrainingPlan;
import com.rtms.entity.enums.PlanStatus;
import com.rtms.entity.enums.TrainingPhase;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TrainingPlanRepository extends JpaRepository<TrainingPlan, Long> {

    boolean existsByTemplate_Id(Integer id);

    /** Khoá dòng giáo án khi thêm/dời buổi tập để hai request cùng lúc không cùng vượt giới hạn ngày/tuần. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from TrainingPlan p where p.id = :id")
    Optional<TrainingPlan> findByIdForUpdate(@Param("id") Long id);

    @Query("select count(p) > 0 from TrainingPlan p where p.horse.id = :horseId and p.status = com.rtms.entity.enums.PlanStatus.ACTIVE "
            + "and p.startDate <= :end and p.endDate >= :start")
    boolean existsActiveOverlapping(@Param("horseId") Long horseId, @Param("start") LocalDate start, @Param("end") LocalDate end);

    /** Như {@link #existsActiveOverlapping} nhưng bỏ qua một giáo án (đang sửa chính nó). */
    @Query("select count(p) > 0 from TrainingPlan p where p.horse.id = :horseId and p.id <> :excludeId "
            + "and p.status = com.rtms.entity.enums.PlanStatus.ACTIVE and p.startDate <= :end and p.endDate >= :start")
    boolean existsActiveOverlappingExcluding(@Param("horseId") Long horseId, @Param("start") LocalDate start,
                                             @Param("end") LocalDate end, @Param("excludeId") Long excludeId);

    /** Giáo án có mẫu nguồn nhưng còn thiếu thông số snapshot (dữ liệu trước khi có snapshot). */
    @Query("select p from TrainingPlan p where p.template is not null and (p.name is null or p.minAgeYears is null "
            + "or p.sessionsPerWeek is null or p.minDistanceM is null or p.maxDistanceM is null or p.lightPct is null "
            + "or p.mediumPct is null or p.heavyPct is null)")
    List<TrainingPlan> findMissingSnapshot();

    Optional<TrainingPlan> findFirstByHorse_IdAndStatusNotOrderByCreatedAtDescIdDesc(Long horseId, PlanStatus status);

    List<TrainingPlan> findByHorse_IdAndStatus(Long horseId, PlanStatus status);

    @Query("select p from TrainingPlan p where p.horse.id in :ids and p.status <> com.rtms.entity.enums.PlanStatus.DELETED")
    List<TrainingPlan> findByHorse_IdIn(@Param("ids") Collection<Long> horseIds);

    List<TrainingPlan> findByStatus(PlanStatus status);

    /** Giáo án đang áp dụng và hết hạn đúng vào một ngày (nhắc gia hạn trước 3 ngày). */
    List<TrainingPlan> findByStatusAndEndDate(PlanStatus status, LocalDate endDate);

    /** Ngựa có giáo án đang áp dụng và phủ ngày đó. */
    @Query("select distinct p.horse.id from TrainingPlan p where p.status = com.rtms.entity.enums.PlanStatus.ACTIVE "
            + "and p.startDate <= :day and p.endDate >= :day")
    List<Long> horseIdsCoveredOn(@Param("day") LocalDate day);

    @Query(value = "select p from TrainingPlan p join fetch p.horse h join fetch p.trainer t where p.status <> com.rtms.entity.enums.PlanStatus.DELETED and "
            + "(:horseId is null or h.id = :horseId) and (:trainerId is null or t.id = :trainerId) "
            + "and (:phase is null or p.phase = :phase) and (:status is null or p.status = :status) "
            // Nhóm 0: đang áp dụng và bao hôm nay; nhóm 1: đang áp dụng, bắt đầu sau (gần nhất trước); nhóm 2: còn lại, kết thúc gần nhất trước.
            + "order by case when p.status = com.rtms.entity.enums.PlanStatus.ACTIVE and p.startDate <= :today and p.endDate >= :today then 0 "
            + "when p.status = com.rtms.entity.enums.PlanStatus.ACTIVE and p.startDate > :today then 1 else 2 end asc, "
            + "case when p.status = com.rtms.entity.enums.PlanStatus.ACTIVE and p.startDate > :today then p.startDate end asc, "
            + "case when p.status = com.rtms.entity.enums.PlanStatus.ACTIVE and p.startDate <= :today and p.endDate >= :today then p.startDate "
            + "else p.endDate end desc, p.id desc",
            countQuery = "select count(p) from TrainingPlan p where p.status <> com.rtms.entity.enums.PlanStatus.DELETED and "
                    + "(:horseId is null or p.horse.id = :horseId) and (:trainerId is null or p.trainer.id = :trainerId) "
                    + "and (:phase is null or p.phase = :phase) and (:status is null or p.status = :status)")
    Page<TrainingPlan> search(@Param("horseId") Long horseId, @Param("trainerId") Long trainerId,
                              @Param("phase") TrainingPhase phase, @Param("status") PlanStatus status, Pageable pageable, @Param("today") LocalDate today);

    long countByTrainer_IdAndStatus(Long trainerId, PlanStatus status);

    List<TrainingPlan> findByTrainer_IdAndStatus(Long trainerId, PlanStatus status);
}
