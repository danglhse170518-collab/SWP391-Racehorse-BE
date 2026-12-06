package com.rtms.repository;

import com.rtms.entity.StockCount;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface StockCountRepository extends JpaRepository<StockCount, Long> {

    Optional<StockCount> findFirstByArea_IdOrderByCountedAtDesc(Integer areaId);

    @Query(value = "select c from StockCount c join fetch c.area join fetch c.countedBy where :areaId is null or c.area.id = :areaId order by c.id desc",
            countQuery = "select count(c) from StockCount c where :areaId is null or c.area.id = :areaId")
    Page<StockCount> search(@Param("areaId") Integer areaId, Pageable pageable);
}
