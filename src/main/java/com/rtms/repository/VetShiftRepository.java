package com.rtms.repository;

import com.rtms.entity.VetShift;
import com.rtms.entity.enums.ShiftType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;

public interface VetShiftRepository extends JpaRepository<VetShift, Long> {
    @Query("""
            select s from VetShift s join fetch s.vet v
            where s.shiftDate between :from and :to and (:vetId is null or v.id = :vetId)
            order by s.shiftDate, s.shiftType, v.id
            """)
    List<VetShift> calendar(LocalDate from, LocalDate to, Long vetId);

    List<VetShift> findByShiftDateAndShiftTypeAndVet_ActiveTrue(LocalDate date, ShiftType shiftType);

    boolean existsByVet_IdAndShiftDateAndShiftType(Long vetId, LocalDate date, ShiftType shiftType);
}
