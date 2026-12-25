package com.rtms.repository;

import com.rtms.entity.PackagePayment;
import com.rtms.entity.enums.PackagePaymentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PackagePaymentRepository extends JpaRepository<PackagePayment, Long> {

    // Webhook và thao tác kiểm tra lại phải đọc cùng trạng thái sau khi lấy khóa.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PackagePayment p join fetch p.horse join fetch p.costEntry where p.orderCode = :code")
    Optional<PackagePayment> findForUpdate(@Param("code") Long code);

    List<PackagePayment> findByCostEntry_IdInOrderByCreatedAtDesc(Collection<Long> costEntryIds);

    List<PackagePayment> findByCostEntry_IdAndStatus(Long costEntryId, PackagePaymentStatus status);

    boolean existsByCostEntry_IdAndStatus(Long costEntryId, PackagePaymentStatus status);
}
