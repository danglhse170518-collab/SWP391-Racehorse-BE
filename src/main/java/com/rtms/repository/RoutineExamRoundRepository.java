package com.rtms.repository;

import com.rtms.entity.RoutineExamRound;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface RoutineExamRoundRepository extends JpaRepository<RoutineExamRound, Long> {
    @EntityGraph(attributePaths = {"area"})
    @Query("select r from RoutineExamRound r where r.scheduledFor between :from and :to order by r.scheduledFor, r.area.id")
    List<RoutineExamRound> inRange(LocalDate from, LocalDate to);

    Optional<RoutineExamRound> findByScheduledForAndArea_Id(LocalDate date, Integer areaId);
}
