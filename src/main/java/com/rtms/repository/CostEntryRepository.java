package com.rtms.repository;

import com.rtms.entity.CostEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface CostEntryRepository extends JpaRepository<CostEntry, Long> {
    List<CostEntry> findBySourceTypeAndSourceId(String sourceType, Long sourceId);

    boolean existsBySourceTypeAndSourceIdAndCostDate(String sourceType, Long sourceId, java.time.LocalDate costDate);

    /** Khoản tính tiền chưa vào hoá đơn nào, tới hết ngày until (Flow 06). */
    @org.springframework.data.jpa.repository.Query("""
            select c from CostEntry c join fetch c.horse h join fetch h.owner
            where c.invoiceLineId is null and c.costDate <= :until and c.category in :categories
            order by h.owner.id, h.id, c.costDate, c.id""")
    List<CostEntry> findUnbilled(@org.springframework.data.repository.query.Param("until") java.time.LocalDate until,
                                 @org.springframework.data.repository.query.Param("categories")
                                 java.util.Collection<com.rtms.entity.enums.CostCategory> categories);

    List<CostEntry> findByHorse_IdAndCostDateBetweenOrderByCostDateAscIdAsc(Long horseId, LocalDate from, LocalDate to);
}
