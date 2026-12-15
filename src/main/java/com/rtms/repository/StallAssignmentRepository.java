package com.rtms.repository;

import com.rtms.entity.StallAssignment;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StallAssignmentRepository extends JpaRepository<StallAssignment, Long> {
    boolean existsByStall_IdAndMovedOutAtIsNull(Integer stallId);

    java.util.List<StallAssignment> findByHorse_IdAndMovedOutAtIsNull(Long horseId);

    java.util.List<StallAssignment> findByHorse_IdOrderByMovedInAtDescIdDesc(Long horseId);

    /** Ngựa có ở một ô của khu trong khoảng thời gian (BR-42: chia vật tư dùng chung). */
    @org.springframework.data.jpa.repository.Query("""
            select distinct a.horse from StallAssignment a
            where a.stall.area.id = :areaId and a.movedInAt < :to and (a.movedOutAt is null or a.movedOutAt >= :from)""")
    java.util.List<com.rtms.entity.Horse> horsesInAreaBetween(
            @org.springframework.data.repository.query.Param("areaId") Integer areaId,
            @org.springframework.data.repository.query.Param("from") java.time.LocalDateTime from,
            @org.springframework.data.repository.query.Param("to") java.time.LocalDateTime to);
}
