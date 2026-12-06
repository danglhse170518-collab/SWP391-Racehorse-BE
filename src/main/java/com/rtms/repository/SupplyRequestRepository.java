package com.rtms.repository;

import com.rtms.entity.SupplyRequest;
import com.rtms.entity.enums.SupplyRequestStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SupplyRequestRepository extends JpaRepository<SupplyRequest, Long> {

    @Query(value = """
            select r from SupplyRequest r join fetch r.supply join fetch r.area join fetch r.requestedBy
            where (:status is null or r.status = :status) and (:requesterId is null or r.requestedBy.id = :requesterId)
            order by r.id desc""",
            countQuery = """
            select count(r) from SupplyRequest r
            where (:status is null or r.status = :status) and (:requesterId is null or r.requestedBy.id = :requesterId)""")
    Page<SupplyRequest> search(@Param("status") SupplyRequestStatus status, @Param("requesterId") Long requesterId,
                               Pageable pageable);

    boolean existsBySupply_IdAndArea_IdAndStatusIn(Integer supplyId, Integer areaId,
                                                   java.util.Collection<SupplyRequestStatus> statuses);
}
