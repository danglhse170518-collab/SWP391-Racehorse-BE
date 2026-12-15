package com.rtms.repository;

import com.rtms.entity.GroomCoverage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface GroomCoverageRepository extends JpaRepository<GroomCoverage, Long> {
    @Query("""
            select c from GroomCoverage c where c.horse.id = :horseId and c.startDate <= :date
              and (c.endDate is null or c.endDate >= :date) order by c.id""")
    List<GroomCoverage> findOnDate(@Param("horseId") Long horseId, @Param("date") LocalDate date);

    @Query("""
            select c from GroomCoverage c where c.horse.id = :horseId and c.startDate <= :to
              and (c.endDate is null or c.endDate >= :from) and (c.endDate is null or c.endDate >= c.startDate)""")
    List<GroomCoverage> findOverlappingForHorse(@Param("horseId") Long horseId, @Param("from") LocalDate from,
                                                @Param("to") LocalDate to);

    @Query("""
            select c from GroomCoverage c where c.substitute.id = :groomId and c.startDate <= :to
              and (c.endDate is null or c.endDate >= :from) and (c.endDate is null or c.endDate >= c.startDate)""")
    List<GroomCoverage> findOverlappingForSubstitute(@Param("groomId") Long groomId, @Param("from") LocalDate from,
                                                     @Param("to") LocalDate to);

    @Query("""
            select c from GroomCoverage c where c.substitute.id = :groomId and c.startDate <= :date
              and (c.endDate is null or c.endDate >= :date)""")
    List<GroomCoverage> findCoveringOn(@Param("groomId") Long groomId, @Param("date") LocalDate date);

    /** Trực thay còn hiệu lực từ ngày date trở đi (đang diễn ra hoặc sắp tới). */
    @Query("""
            select c from GroomCoverage c where (c.endDate is null or c.endDate >= :date)
              and (c.endDate is null or c.endDate >= c.startDate) order by c.startDate, c.id""")
    List<GroomCoverage> findCurrentFrom(@Param("date") LocalDate date);

    List<GroomCoverage> findByLeave_IdOrderByIdAsc(Long leaveId);
}
