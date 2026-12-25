package com.rtms.repository;

import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.SessionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface TrainingSessionRepository extends JpaRepository<TrainingSession, Long> {

    boolean existsByPlan_Id(Long id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    List<TrainingSession> findByPlan_IdAndStatusInOrderByIdAsc(Long planId, Collection<SessionStatus> statuses);
    java.util.List<TrainingSession> findByGroom_IdAndSessionDateBetween(Long id, java.time.LocalDate start,
                                                                      java.time.LocalDate end);


    /** Nạp buổi có khoá ghi (FOR UPDATE): các yêu cầu cùng buổi xếp hàng, ví dụ nhập sinh hiệu. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from TrainingSession s where s.id = :id")
    java.util.Optional<TrainingSession> findByIdForUpdate(@Param("id") Long id);

    List<TrainingSession> findByPlan_IdOrderBySessionDateAscStartTimeAscIdAsc(Long planId);

    /** Buổi tập của một ngựa trong khoảng ngày, theo trạng thái (dùng cho giới hạn ngày, nghỉ 48h, tải tuần). */
    @Query("select s from TrainingSession s join fetch s.plan p where p.horse.id = :horseId "
            + "and s.sessionDate between :from and :to and s.status in :statuses")
    List<TrainingSession> findOfHorse(@Param("horseId") Long horseId, @Param("from") LocalDate from,
                                      @Param("to") LocalDate to, @Param("statuses") Collection<SessionStatus> statuses);

    /** Buổi còn hiệu lực trong một ngày (mọi ngựa) để đếm chỗ và tìm người giữ ca. */
    @Query("select s from TrainingSession s join fetch s.plan p join fetch p.horse h left join fetch h.trainer "
            + "where s.sessionDate = :date and s.status in :statuses")
    List<TrainingSession> findOccupying(@Param("date") LocalDate date, @Param("statuses") Collection<SessionStatus> statuses);

    /**
     * Như {@link #findOccupying} nhưng đọc có khoá (FOR UPDATE) và không fetch join, để sau khi khoá dòng ca vẫn đếm đúng
     * dữ liệu mới nhất ở mức cô lập REPEATABLE READ và không khoá thêm dòng ngựa của người khác.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from TrainingSession s where s.sessionDate = :date and s.status in :statuses")
    List<TrainingSession> findOccupyingForUpdate(@Param("date") LocalDate date, @Param("statuses") Collection<SessionStatus> statuses);

    /** Mọi buổi của một ngựa, ngày mới nhất trước (danh sách của chủ ngựa). */
    @Query(value = "select s from TrainingSession s join fetch s.plan p join fetch p.horse h left join fetch s.groom "
            + "where h.id = :horseId order by s.sessionDate desc, s.startTime desc, s.id desc",
            countQuery = "select count(s) from TrainingSession s where s.plan.horse.id = :horseId")
    org.springframework.data.domain.Page<TrainingSession> findOfHorsePaged(@Param("horseId") Long horseId,
                                                                          org.springframework.data.domain.Pageable pageable);

    /** Bảng lịch tập trong ngày (cả ngựa, Groom và giáo án để không phát sinh truy vấn từng dòng). */
    @Query("select s from TrainingSession s join fetch s.plan p join fetch p.horse h left join fetch s.groom "
            + "where s.sessionDate = :date order by s.startTime asc, s.id asc")
    List<TrainingSession> findBoard(@Param("date") LocalDate date);

    /** Buổi còn ở trạng thái đã lên lịch tính đến hết một ngày: job đánh dấu Bỏ lỡ. */
    @Query("select s from TrainingSession s join fetch s.plan p join fetch p.horse "
            + "where s.status = com.rtms.entity.enums.SessionStatus.PLANNED and s.sessionDate <= :date")
    List<TrainingSession> findPlannedUpTo(@Param("date") LocalDate date);

    /** Buổi Đã lên lịch hoặc Tạm chặn từ một ngày trở đi của một ngựa: huỷ khi đổi Head Trainer phụ trách. */
    @Query("select s from TrainingSession s join fetch s.plan p join fetch p.horse h left join fetch s.groom "
            + "where h.id = :horseId and s.sessionDate >= :from "
            + "and s.status in (com.rtms.entity.enums.SessionStatus.PLANNED, com.rtms.entity.enums.SessionStatus.BLOCKED)")
    List<TrainingSession> findFutureOpenOfHorse(@Param("horseId") Long horseId, @Param("from") LocalDate from);

    /** Buổi còn lên lịch từ một ngày trở đi của một ngựa: khi bị khoá huấn luyện thì huỷ (BR-14); service lọc theo cường độ và sức khoẻ. */
    @Query("select s from TrainingSession s join fetch s.plan p where p.horse.id = :horseId "
            + "and s.status in (com.rtms.entity.enums.SessionStatus.PLANNED, com.rtms.entity.enums.SessionStatus.BLOCKED) and s.sessionDate >= :from")
    List<TrainingSession> findFutureDemanding(@Param("horseId") Long horseId, @Param("from") LocalDate from);

    /** Như {@link #findFutureDemanding} nhưng cho mọi ngựa đang bị khoá (cờ trên ngựa hoặc có id trong danh sách khoá mở). */
    @Query("select s from TrainingSession s join fetch s.plan p join fetch p.horse h "
            + "where s.status in (com.rtms.entity.enums.SessionStatus.PLANNED, com.rtms.entity.enums.SessionStatus.BLOCKED) and s.sessionDate >= :from "
            + "and (h.trainingLocked = true or h.id in :lockedIds or h.healthStatus in "
            + "(com.rtms.entity.enums.HealthStatus.INJURED, com.rtms.entity.enums.HealthStatus.QUARANTINE))")
    List<TrainingSession> findFutureDemandingOfLocked(@Param("from") LocalDate from, @Param("lockedIds") Collection<Long> lockedIds);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    List<TrainingSession> findByPlan_Horse_IdAndStatusInOrderByIdAsc(Long horseId, Collection<SessionStatus> statuses);

    List<TrainingSession> findByPlan_Horse_IdAndStatus(Long horseId, SessionStatus status);

    @Query("select s from TrainingSession s where s.plan.id = :planId "
            + "and s.status in (com.rtms.entity.enums.SessionStatus.PLANNED, com.rtms.entity.enums.SessionStatus.BLOCKED) and s.sessionDate > :after")
    List<TrainingSession> findPlannedAfter(@Param("planId") Long planId, @Param("after") LocalDate after);

    /** Ba buổi gần nhất đã có đánh giá (BR-62). */
    List<TrainingSession> findTop3ByPlan_Horse_IdAndRatingIsNotNullOrderByEvaluatedAtDescIdDesc(Long horseId);

    /** Các buổi gần nhất đã khép lại (Đã tập hoặc Bỏ lỡ), mới nhất trước: để biết có bỏ lỡ liên tiếp không. */
    List<TrainingSession> findByPlan_Horse_IdAndStatusInOrderBySessionDateDescIdDesc(Long horseId, Collection<SessionStatus> statuses,
                                                                                     org.springframework.data.domain.Pageable pageable);

    /** Buổi Vừa/Nặng (và mọi buổi của ngựa gói nâng cao) đã tập xong từ một thời điểm, chưa có chỉ số nào: danh sách chờ nhập của bác sĩ (ngựa của mình hoặc chưa có bác sĩ). */
    @Query("select s from TrainingSession s join fetch s.plan p join fetch p.horse h "
            + "where s.status = com.rtms.entity.enums.SessionStatus.DONE and s.completedAt >= :since "
            + "and (s.intensity in (com.rtms.entity.enums.SessionIntensity.MEDIUM, com.rtms.entity.enums.SessionIntensity.HEAVY) "
            + "or coalesce(s.packageAtCompletion, h.servicePackage) is null or coalesce(s.packageAtCompletion, h.servicePackage) = com.rtms.entity.enums.ServicePackage.ADVANCED) "
            + "and (h.vet is null or h.vet.id = :vetId) "
            + "and not exists (select 1 from VitalSign v where v.session = s) order by s.completedAt asc, s.id asc")
    List<TrainingSession> findAwaitingVitals(@Param("since") java.time.LocalDateTime since, @Param("vetId") Long vetId);

    /** Buổi Vừa/Nặng (và mọi buổi của ngựa gói nâng cao) xong trong khoảng thời gian, chưa có chỉ số, ngựa có bác sĩ: job nhắc lần hai khi sắp hết hạn nhập. */
    @Query("select s from TrainingSession s join fetch s.plan p join fetch p.horse h join fetch h.vet "
            + "where s.status = com.rtms.entity.enums.SessionStatus.DONE and s.completedAt >= :from and s.completedAt < :to "
            + "and (s.intensity in (com.rtms.entity.enums.SessionIntensity.MEDIUM, com.rtms.entity.enums.SessionIntensity.HEAVY) "
            + "or coalesce(s.packageAtCompletion, h.servicePackage) is null or coalesce(s.packageAtCompletion, h.servicePackage) = com.rtms.entity.enums.ServicePackage.ADVANCED) "
            + "and not exists (select 1 from VitalSign v where v.session = s)")
    List<TrainingSession> findAwaitingVitalsCompletedBetween(@Param("from") java.time.LocalDateTime from,
                                                             @Param("to") java.time.LocalDateTime to);

    /** Buổi Đã tập và HLV đã lưu đánh giá (evaluatedAt khác null), mới nhất trước: thể trạng ngựa hiển thị cho chủ ngựa. Lọc trước khi phân trang. */
    @Query("select s from TrainingSession s where s.plan.horse.id = :horseId "
            + "and s.status = com.rtms.entity.enums.SessionStatus.DONE and s.evaluatedAt is not null "
            + "order by s.sessionDate desc, s.id desc")
    List<TrainingSession> findEvaluatedDoneOfHorse(@Param("horseId") Long horseId,
                                                   org.springframework.data.domain.Pageable pageable);

    List<TrainingSession> findTop10ByPlan_Horse_IdAndStatusOrderBySessionDateDescIdDesc(Long horseId, SessionStatus status);
}
