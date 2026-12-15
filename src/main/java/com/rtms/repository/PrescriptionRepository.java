package com.rtms.repository;

import com.rtms.entity.Prescription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface PrescriptionRepository extends JpaRepository<Prescription, Long> {

    /** Đơn thuốc còn hiệu lực trong ngày (BR-26: sinh việc cho thuốc theo liều). */
    @Query("""
            select p from Prescription p join fetch p.record r join fetch r.horse join fetch p.supply
            where p.startDate <= :day and p.endDate >= :day and p.dosesPerDay is not null""")
    List<Prescription> findActiveOn(@Param("day") LocalDate day);
}
