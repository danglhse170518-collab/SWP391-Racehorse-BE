package com.rtms.repository;

import com.rtms.entity.DailyHealthCheck;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DailyHealthCheckRepository extends JpaRepository<DailyHealthCheck, Long> {
    Optional<DailyHealthCheck> findByHorse_IdAndCheckDate(Long horseId, LocalDate date);

    @EntityGraph(attributePaths = "groom")
    Page<DailyHealthCheck> findByHorse_IdOrderByCheckDateDesc(Long horseId, Pageable pageable);

    List<DailyHealthCheck> findByHorse_IdInAndCheckDateBetween(Collection<Long> horses, LocalDate start, LocalDate end);
}
