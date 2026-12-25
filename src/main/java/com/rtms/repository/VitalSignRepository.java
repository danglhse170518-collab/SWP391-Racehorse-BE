package com.rtms.repository;

import com.rtms.entity.VitalSign;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface VitalSignRepository extends JpaRepository<VitalSign, Long> {

    List<VitalSign> findBySession_IdOrderByRecordedAtDescIdDesc(Long sessionId);

    @EntityGraph(attributePaths = {"session.plan.horse", "recordedBy"})
    @Query("""
            select v from VitalSign v join v.session s join s.plan.horse h
            where h.trainer.id = :trainerId and (:horseId is null or h.id = :horseId)
              and s.status = com.rtms.entity.enums.SessionStatus.DONE
              and (:alertsOnly = false or exists (
                  select a.id from ThresholdAlert a where a.vitalSign = v and a.createdBy is null and a.horse = h))
            order by v.recordedAt desc, v.id desc
            """)
    Page<VitalSign> trainerResults(@Param("trainerId") Long trainerId, @Param("horseId") Long horseId,
                                   @Param("alertsOnly") boolean alertsOnly, Pageable pageable);

    boolean existsBySession_Id(Long sessionId);

    List<VitalSign> findBySession_IdIn(Collection<Long> sessionIds);

    /** Các chỉ số sau buổi tập của một ngựa có ghi cân nặng, mới nhất trước (dùng để hiển thị cân nặng ở Flow 02). */
    @Query("""
            select v from VitalSign v
            where v.session.plan.horse.id = :horseId and v.weightKg is not null
            order by v.recordedAt desc, v.id desc
            """)
    List<VitalSign> findWeighedByHorse(@Param("horseId") Long horseId, Pageable pageable);

    /** Như {@link #findWeighedByHorse} nhưng chỉ lấy chỉ số của buổi Đã tập mà HLV đã lưu đánh giá (cân nặng hiển thị cho chủ ngựa). */
    @Query("""
            select v from VitalSign v join v.session s
            where s.plan.horse.id = :horseId and s.status = com.rtms.entity.enums.SessionStatus.DONE
              and s.evaluatedAt is not null and v.weightKg is not null
            order by v.recordedAt desc, v.id desc
            """)
    List<VitalSign> findWeighedOfEvaluatedByHorse(@Param("horseId") Long horseId, Pageable pageable);
}
