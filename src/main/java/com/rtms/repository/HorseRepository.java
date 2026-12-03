package com.rtms.repository;

import com.rtms.entity.Horse;
import com.rtms.entity.enums.LifeStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface HorseRepository extends JpaRepository<Horse, Long> {

    /** Ngựa có ô chuồng theo trạng thái vòng đời (Flow 04: sinh việc chăm sóc hằng ngày). */
    @Query("""
            select h from Horse h join fetch h.stall s join fetch s.area left join fetch s.groom
            where h.lifeStatus = :status order by h.id""")
    List<Horse> findInStallsByLifeStatus(@Param("status") LifeStatus status);
}
