package com.rtms.repository;

import com.rtms.entity.SupplyTransaction;
import com.rtms.entity.enums.SupplyTxType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;

public interface SupplyTransactionRepository extends JpaRepository<SupplyTransaction, Long> {

    @Query(value = """
            select t from SupplyTransaction t join fetch t.supply join fetch t.area left join fetch t.horse
            left join fetch t.createdBy
            where (:areaId is null or t.area.id = :areaId) and (:supplyId is null or t.supply.id = :supplyId)
            order by t.id desc""",
            countQuery = """
            select count(t) from SupplyTransaction t
            where (:areaId is null or t.area.id = :areaId) and (:supplyId is null or t.supply.id = :supplyId)""")
    Page<SupplyTransaction> search(@Param("areaId") Integer areaId, @Param("supplyId") Integer supplyId,
                                   Pageable pageable);

    /** Chi phí vật tư dùng chung theo khu trong khoảng thời gian: [areaId, tổng tiền] (BR-42). */
    @Query("""
            select t.area.id, sum(-t.quantity * t.unitPrice) from SupplyTransaction t
            where t.txType = com.rtms.entity.enums.SupplyTxType.SHARED_USE
              and t.createdAt >= :from and t.createdAt < :to
            group by t.area.id""")
    java.util.List<Object[]> sharedUseCostByArea(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** Tổng lượng (có dấu) theo loại, của một vật tư trong một khu, từ một mốc thời gian (BR-46). */
    @Query("""
            select coalesce(sum(t.quantity), 0) from SupplyTransaction t
            where t.supply.id = :supplyId and t.area.id = :areaId and t.txType in :types
              and (:since is null or t.createdAt > :since)""")
    BigDecimal sumQuantity(@Param("supplyId") Integer supplyId, @Param("areaId") Integer areaId,
                           @Param("types") Collection<SupplyTxType> types, @Param("since") LocalDateTime since);
}
