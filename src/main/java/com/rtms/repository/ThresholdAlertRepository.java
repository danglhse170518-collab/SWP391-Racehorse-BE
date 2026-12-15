package com.rtms.repository;

import com.rtms.entity.ThresholdAlert;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface ThresholdAlertRepository extends JpaRepository<ThresholdAlert, Long> {

    /** Cảnh báo chưa xử lý lên đầu, mới nhất trước. handled: null = tất cả, true/false = lọc. */
    @Query(value = "select a from ThresholdAlert a join fetch a.horse h join fetch a.vitalSign v where "
            + "(:horseId is null or h.id = :horseId) "
            + "and (:handled is null or (:handled = true and a.handledAt is not null) or (:handled = false and a.handledAt is null)) "
            + "order by case when a.handledAt is null then 0 else 1 end, a.id desc",
            countQuery = "select count(a) from ThresholdAlert a where (:horseId is null or a.horse.id = :horseId) "
                    + "and (:handled is null or (:handled = true and a.handledAt is not null) or (:handled = false and a.handledAt is null))")
    Page<ThresholdAlert> search(@Param("horseId") Long horseId, @Param("handled") Boolean handled, Pageable pageable);

    long countByHorse_IdAndHandledAtIsNull(Long horseId);

    long countByHandledAtIsNull();

    List<ThresholdAlert> findTop20ByHandledAtIsNullOrderByIdDesc();

    /** Số cảnh báo của ngựa kể từ một thời điểm (tính theo lúc nhập chỉ số): điều kiện đề xuất hạ phase (BR-62). */
    @Query("select count(a) from ThresholdAlert a where a.horse.id = :horseId and a.vitalSign.recordedAt >= :since")
    long countSince(@Param("horseId") Long horseId, @Param("since") LocalDateTime since);

    /** Cảnh báo vượt ngưỡng của ngựa trong khoảng thời gian (báo cáo tuần). */
    @Query("select count(a) from ThresholdAlert a where a.horse.id = :horseId and a.vitalSign.recordedAt >= :from and a.vitalSign.recordedAt < :to")
    long countBetween(@Param("horseId") Long horseId, @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}
