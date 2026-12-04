package com.rtms.repository;

import com.rtms.entity.Stall;
import com.rtms.entity.User;
import com.rtms.entity.enums.StallStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface StallRepository extends JpaRepository<Stall, Integer> {
    boolean existsByCode(String code);

    List<Stall> findByGroom_IdAndStatusNotOrderByCode(Long groomId, StallStatus status);

    /** Các khu có ô chuồng (chưa đóng) do Groom phụ trách (Flow 04). */
    @Query("""
            select distinct s.area.id from Stall s
            where s.groom.id = :groomId and s.status <> com.rtms.entity.enums.StallStatus.CLOSED""")
    List<Integer> findAreaIdsByGroom(@Param("groomId") Long groomId);

    /** Groom đang phụ trách ô chuồng trong một khu (Flow 04: báo tồn kho thấp). */
    @Query("""
            select distinct s.groom from Stall s
            where s.area.id = :areaId and s.status <> com.rtms.entity.enums.StallStatus.CLOSED and s.groom is not null""")
    List<User> findGroomsByArea(@Param("areaId") Integer areaId);
}
