package com.rtms.repository;

import com.rtms.entity.ThresholdAlert;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface ThresholdAlertRepository extends JpaRepository<ThresholdAlert, Long> {

    @EntityGraph(attributePaths = {"horse", "vitalSign", "handledBy"})
    List<ThresholdAlert> findByVitalSign_IdInAndCreatedByIsNullOrderByIdAsc(List<Long> vitalIds);

    /** Chỉ hiện cảnh báo tự động sau tập của ngựa phụ trách khi người xem là HLV. */
    @EntityGraph(attributePaths = {"horse", "vitalSign", "handledBy"})
    @Query("""
            select a from ThresholdAlert a join a.horse h left join a.vitalSign.session s left join s.plan p
            where (:horseId is null or h.id = :horseId)
              and (:trainerId is null or (h.trainer.id = :trainerId and a.createdBy is null
                   and s.status = com.rtms.entity.enums.SessionStatus.DONE and p.horse.id = h.id))
              and (:handled is null or (:handled = true and a.handledAt is not null)
                   or (:handled = false and a.handledAt is null))
            order by case when a.handledAt is null then 0 else 1 end, a.id desc
            """)
    Page<ThresholdAlert> search(@Param("horseId") Long horseId, @Param("handled") Boolean handled,
                                @Param("trainerId") Long trainerId, Pageable pageable);

    long countByHorse_IdAndHandledAtIsNull(Long horseId);

    /** Cảnh báo chưa xử lý của ngựa thuộc buổi Đã tập mà HLV đã lưu đánh giá (số hiển thị cho chủ ngựa); ngựa phải khớp ở cả cảnh báo và buổi tập. */
    @Query("""
            select count(a) from ThresholdAlert a join a.vitalSign v join v.session s
            where a.horse.id = :horseId and s.plan.horse.id = :horseId and a.handledAt is null
              and s.status = com.rtms.entity.enums.SessionStatus.DONE and s.evaluatedAt is not null
            """)
    long countOpenOfEvaluatedSessions(@Param("horseId") Long horseId);

    /** Số cảnh báo của ngựa kể từ một thời điểm (tính theo lúc nhập chỉ số): điều kiện đề xuất hạ phase (BR-62). */
    @Query("select count(a) from ThresholdAlert a where a.horse.id = :horseId and a.vitalSign.recordedAt >= :since")
    long countSince(@Param("horseId") Long horseId, @Param("since") LocalDateTime since);

    /** Cảnh báo vượt ngưỡng của ngựa trong khoảng thời gian (báo cáo tuần). */
    @Query("select count(a) from ThresholdAlert a where a.horse.id = :horseId and a.vitalSign.recordedAt >= :from and a.vitalSign.recordedAt < :to")
    long countBetween(@Param("horseId") Long horseId, @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** Số cảnh báo của ngựa thuộc tập buổi tập cho trước (báo cáo tuần của chủ ngựa: chỉ buổi đã đánh giá). */
    @Query("select count(a) from ThresholdAlert a where a.horse.id = :horseId and a.vitalSign.session.id in :sessionIds")
    long countOfSessions(@Param("horseId") Long horseId, @Param("sessionIds") List<Long> sessionIds);
}
