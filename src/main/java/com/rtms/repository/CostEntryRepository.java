package com.rtms.repository;

import com.rtms.entity.CostEntry;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface CostEntryRepository extends JpaRepository<CostEntry, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CostEntry c join fetch c.horse where c.id = :id")
    Optional<CostEntry> findForPayment(@Param("id") Long id);

    List<CostEntry> findBySourceTypeAndSourceId(String sourceType, Long sourceId);

    List<CostEntry> findBySourceTypeAndHorse_Owner_IdOrderByCostDateDescIdDesc(String sourceType, Long ownerId);

    List<CostEntry> findBySourceTypeAndCostDateOrderByIdAsc(String sourceType, LocalDate costDate);

    boolean existsBySourceTypeAndSourceIdAndCostDate(String sourceType, Long sourceId, java.time.LocalDate costDate);

    List<CostEntry> findByHorse_IdAndCostDateBetweenOrderByCostDateAscIdAsc(Long horseId, LocalDate from, LocalDate to);
}
