package com.rtms.repository;

import com.rtms.entity.CostEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface CostEntryRepository extends JpaRepository<CostEntry, Long> {
    List<CostEntry> findBySourceTypeAndSourceId(String sourceType, Long sourceId);

    List<CostEntry> findByHorse_IdAndCostDateBetweenOrderByCostDateAscIdAsc(Long horseId, LocalDate from, LocalDate to);
}
