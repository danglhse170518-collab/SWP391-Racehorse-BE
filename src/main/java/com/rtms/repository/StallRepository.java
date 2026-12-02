package com.rtms.repository;

import com.rtms.entity.Stall;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface StallRepository extends JpaRepository<Stall, Integer> {

    /** Ô chuồng đang hoạt động, chưa có ngựa nào ở. */
    @Query("""
            select s from Stall s join fetch s.area left join fetch s.groom
            where s.active = true and s.area.medicineStore = false
              and not exists (select h.id from Horse h where h.stall = s)
            order by s.area.name, s.code
            """)
    List<Stall> findAvailable();

    boolean existsByCode(String code);
}
