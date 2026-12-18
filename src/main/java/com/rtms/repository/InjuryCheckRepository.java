package com.rtms.repository;

import com.rtms.entity.InjuryCheck;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public interface InjuryCheckRepository extends JpaRepository<InjuryCheck, Long> {
    @Query("""
        select c from InjuryCheck c where c.horse.id = :horseId and (
            (c.supplementDate is null and c.checkedAt >= :start and c.checkedAt < :endTime)
            or (c.supplementDate >= :firstDay and c.supplementDate < :endDay))
        order by c.checkedAt desc, c.id desc
        """)
    List<InjuryCheck> forSchedule(Long horseId, LocalDateTime start, LocalDateTime endTime,
                                  LocalDate firstDay, LocalDate endDay);
}
