package com.rtms.repository;

import com.rtms.entity.PackagePayment;
import com.rtms.entity.enums.PackagePaymentStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface PackagePaymentRepository extends JpaRepository<PackagePayment, Long> {

    List<PackagePayment> findByCostEntry_IdInOrderByCreatedAtDesc(Collection<Long> costEntryIds);

    List<PackagePayment> findByCostEntry_IdAndStatus(Long costEntryId, PackagePaymentStatus status);

    boolean existsByCostEntry_IdAndStatus(Long costEntryId, PackagePaymentStatus status);
}
