package com.rtms.repository;

import com.rtms.entity.SessionCancelRequest;
import com.rtms.entity.enums.CancelRequestStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface SessionCancelRequestRepository extends JpaRepository<SessionCancelRequest, Long> {

    boolean existsBySession_Id(Long id);

    /** Đang chờ: buổi sắp diễn ra gần nhất trước; đã xử lý: mới nhất trước. */
    String PENDING_FIRST_ORDER = "order by case when r.status = com.rtms.entity.enums.CancelRequestStatus.PENDING then 0 else 1 end asc, "
            + "case when r.status = com.rtms.entity.enums.CancelRequestStatus.PENDING then s.sessionDate end asc, "
            + "case when r.status = com.rtms.entity.enums.CancelRequestStatus.PENDING then s.startTime end asc, r.id desc";

    boolean existsBySession_IdAndStatus(Long sessionId, CancelRequestStatus status);

    List<SessionCancelRequest> findBySession_IdAndStatus(Long sessionId, CancelRequestStatus status);

    /** Yêu cầu của một Groom, mới nhất trước (status null = tất cả). */
    @Query("select r from SessionCancelRequest r join fetch r.session s join fetch s.plan p join fetch p.horse "
            + "where r.groom.id = :groomId and (:status is null or r.status = :status) " + PENDING_FIRST_ORDER)
    List<SessionCancelRequest> ofGroom(@Param("groomId") Long groomId, @Param("status") CancelRequestStatus status);

    /** Yêu cầu của ngựa do một Head Trainer phụ trách (trainerId null = mọi ngựa, dành cho Manager). */
    @Query("select r from SessionCancelRequest r join fetch r.session s join fetch s.plan p join fetch p.horse h "
            + "where (:trainerId is null or h.trainer.id = :trainerId) and (:status is null or r.status = :status) "
            + PENDING_FIRST_ORDER)
    List<SessionCancelRequest> ofTrainer(@Param("trainerId") Long trainerId, @Param("status") CancelRequestStatus status);

    /** Đóng các yêu cầu đang chờ của những buổi không còn ở trạng thái có thể huỷ. */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("update SessionCancelRequest r set r.status = com.rtms.entity.enums.CancelRequestStatus.EXPIRED, r.handledAt = :now "
            + "where r.status = com.rtms.entity.enums.CancelRequestStatus.PENDING and r.session.id in :sessionIds")
    int expirePending(@Param("sessionIds") Collection<Long> sessionIds, @Param("now") LocalDateTime now);
}
