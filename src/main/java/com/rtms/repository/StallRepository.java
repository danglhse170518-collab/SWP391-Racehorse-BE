package com.rtms.repository;

import com.rtms.entity.Stall;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface StallRepository extends JpaRepository<Stall, Integer> {
    boolean existsByCode(String code);

    /** Ô chuồng đang dùng, không thuộc kho thuốc và chưa có ngựa (BR-11). */
    @Query("""
            select s from Stall s join fetch s.area a left join fetch s.groom
            where s.active = true and a.medicineStore = false
              and not exists (select h.id from Horse h where h.stall = s)
            order by s.code""")
    List<Stall> findAvailable();
}
