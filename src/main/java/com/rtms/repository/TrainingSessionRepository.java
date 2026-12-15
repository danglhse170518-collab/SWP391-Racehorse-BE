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

    List<TrainingSession> findByPlan_IdOrderBySessionDateAscStartTimeAscIdAsc(Long planId);

    /** Buổi tập của một ngựa trong khoảng ngày, theo trạng thái (dùng cho giới hạn ngày, nghỉ 48h, tải tuần). */
    @Query("select s from TrainingSession s join fetch s.plan p where p.horse.id = :horseId "
            + "and s.sessionDate between :from and :to and s.status in :statuses")
    List<TrainingSession> findOfHorse(@Param("horseId") Long horseId, @Param("from") LocalDate from,
                                      @Param("to") LocalDate to, @Param("statuses") Collection<SessionStatus> statuses);

    /**
     * Buổi cùng ngày, có giờ kết thúc, của một ngựa hoặc của Head Trainer phụ trách ngựa, theo các trạng thái đưa vào:
     * nguồn để kiểm tra trùng lịch (service lọc phần giao nhau về giờ).
     */
    @Query("select s from TrainingSession s join fetch s.plan p join fetch p.horse h "
            + "where s.sessionDate = :date and s.endTime is not null and s.status in :statuses "
            + "and (h.id = :horseId or h.trainer.id = :trainerId)")
    List<TrainingSession> findSameDayForConflict(@Param("date") LocalDate date, @Param("horseId") Long horseId,
                                                 @Param("trainerId") Long trainerId,
                                                 @Param("statuses") Collection<SessionStatus> statuses);

    /** Mọi buổi của một ngựa, ngày mới nhất trước (danh sách của chủ ngựa). */
    @Query(value = "select s from TrainingSession s join fetch s.plan p join fetch p.horse h left join fetch s.groom "
            + "where h.id = :horseId order by s.sessionDate desc, s.id desc",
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

    /** Buổi Vừa/Nặng còn lên lịch từ một ngày trở đi của một ngựa: khi bị khoá huấn luyện thì huỷ (BR-14). */
    @Query("select s from TrainingSession s join fetch s.plan p where p.horse.id = :horseId "
            + "and s.status in (com.rtms.entity.enums.SessionStatus.PLANNED, com.rtms.entity.enums.SessionStatus.BLOCKED) and s.sessionDate >= :from "
            + "and s.intensity in (com.rtms.entity.enums.SessionIntensity.MEDIUM, com.rtms.entity.enums.SessionIntensity.HEAVY)")
    List<TrainingSession> findFutureDemanding(@Param("horseId") Long horseId, @Param("from") LocalDate from);

    /** Như {@link #findFutureDemanding} nhưng cho mọi ngựa đang bị khoá (cờ trên ngựa hoặc có id trong danh sách khoá mở). */
    @Query("select s from TrainingSession s join fetch s.plan p join fetch p.horse h "
            + "where s.status in (com.rtms.entity.enums.SessionStatus.PLANNED, com.rtms.entity.enums.SessionStatus.BLOCKED) and s.sessionDate >= :from "
            + "and s.intensity in (com.rtms.entity.enums.SessionIntensity.MEDIUM, com.rtms.entity.enums.SessionIntensity.HEAVY) "
            + "and (h.trainingLocked = true or h.id in :lockedIds)")
    List<TrainingSession> findFutureDemandingOfLocked(@Param("from") LocalDate from, @Param("lockedIds") Collection<Long> lockedIds);

    List<TrainingSession> findByPlan_Horse_IdAndStatus(Long horseId, SessionStatus status);

    @Query("select s from TrainingSession s where s.plan.id = :planId "
            + "and s.status in (com.rtms.entity.enums.SessionStatus.PLANNED, com.rtms.entity.enums.SessionStatus.BLOCKED) and s.sessionDate > :after")
    List<TrainingSession> findPlannedAfter(@Param("planId") Long planId, @Param("after") LocalDate after);

    /** Ba buổi gần nhất đã có đánh giá (BR-62). */
    List<TrainingSession> findTop3ByPlan_Horse_IdAndRatingIsNotNullOrderByEvaluatedAtDescIdDesc(Long horseId);

    /** Các buổi gần nhất đã khép lại (Đã tập hoặc Bỏ lỡ), mới nhất trước: để biết có bỏ lỡ liên tiếp không. */
    List<TrainingSession> findByPlan_Horse_IdAndStatusInOrderBySessionDateDescIdDesc(Long horseId, Collection<SessionStatus> statuses,
                                                                                     org.springframework.data.domain.Pageable pageable);

    /** Buổi Vừa/Nặng đã tập xong từ một thời điểm, chưa có chỉ số nào: danh sách chờ nhập của bác sĩ (ngựa của mình hoặc chưa có bác sĩ). */
    @Query("select s from TrainingSession s join fetch s.plan p join fetch p.horse h "
            + "where s.status = com.rtms.entity.enums.SessionStatus.DONE and s.completedAt >= :since "
            + "and s.intensity in (com.rtms.entity.enums.SessionIntensity.MEDIUM, com.rtms.entity.enums.SessionIntensity.HEAVY) "
            + "and (h.vet is null or h.vet.id = :vetId) "
            + "and not exists (select 1 from VitalSign v where v.session = s) order by s.completedAt asc, s.id asc")
    List<TrainingSession> findAwaitingVitals(@Param("since") java.time.LocalDateTime since, @Param("vetId") Long vetId);

    /** Buổi Vừa/Nặng xong trong khoảng thời gian, chưa có chỉ số, ngựa có bác sĩ: job nhắc lần hai khi sắp hết hạn nhập. */
    @Query("select s from TrainingSession s join fetch s.plan p join fetch p.horse h join fetch h.vet "
            + "where s.status = com.rtms.entity.enums.SessionStatus.DONE and s.completedAt >= :from and s.completedAt < :to "
            + "and s.intensity in (com.rtms.entity.enums.SessionIntensity.MEDIUM, com.rtms.entity.enums.SessionIntensity.HEAVY) "
            + "and not exists (select 1 from VitalSign v where v.session = s)")
    List<TrainingSession> findAwaitingVitalsCompletedBetween(@Param("from") java.time.LocalDateTime from,
                                                             @Param("to") java.time.LocalDateTime to);

    List<TrainingSession> findTop10ByPlan_Horse_IdAndStatusOrderBySessionDateDescIdDesc(Long horseId, SessionStatus status);
}
