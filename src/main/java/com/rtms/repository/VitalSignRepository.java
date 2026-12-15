package com.rtms.repository;

import com.rtms.entity.VitalSign;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface VitalSignRepository extends JpaRepository<VitalSign, Long> {

    List<VitalSign> findBySession_IdOrderByRecordedAtDescIdDesc(Long sessionId);

    boolean existsBySession_Id(Long sessionId);

    List<VitalSign> findBySession_IdIn(Collection<Long> sessionIds);

    /** Các chỉ số sau buổi tập của một ngựa có ghi cân nặng, mới nhất trước (dùng để hiển thị cân nặng ở Flow 02). */
    @Query("""
            select v from VitalSign v
            where v.session.plan.horse.id = :horseId and v.weightKg is not null
            order by v.recordedAt desc, v.id desc
            """)
    List<VitalSign> findWeighedByHorse(@Param("horseId") Long horseId, Pageable pageable);
}
