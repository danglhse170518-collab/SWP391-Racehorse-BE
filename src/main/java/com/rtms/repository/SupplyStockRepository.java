package com.rtms.repository;

import com.rtms.entity.SupplyStock;
import com.rtms.entity.SupplyStockId;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SupplyStockRepository extends JpaRepository<SupplyStock, SupplyStockId> {

    /** Khoá dòng tồn kho khi trừ/cộng, để hai người thao tác cùng lúc không làm sai số. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SupplyStock s where s.id.supplyId = :supplyId and s.id.areaId = :areaId")
    Optional<SupplyStock> findForUpdate(@Param("supplyId") Integer supplyId, @Param("areaId") Integer areaId);

    @Query("""
            select s from SupplyStock s join fetch s.supply join fetch s.area
            where (:areaId is null or s.area.id = :areaId) and s.area.id in :areaIds""")
    List<SupplyStock> findInAreas(@Param("areaId") Integer areaId, @Param("areaIds") List<Integer> areaIds);

    @Query("select s from SupplyStock s join fetch s.supply join fetch s.area where :areaId is null or s.area.id = :areaId")
    List<SupplyStock> findByArea(@Param("areaId") Integer areaId);
}
