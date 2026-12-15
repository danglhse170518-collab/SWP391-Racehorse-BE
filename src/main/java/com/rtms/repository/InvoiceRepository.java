package com.rtms.repository;

import com.rtms.entity.Invoice;
import com.rtms.entity.enums.InvoiceStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {

    boolean existsByOwner_IdAndPeriodMonth(Long ownerId, String periodMonth);

    List<Invoice> findByOwner_IdAndStatusNotOrderByIdDesc(Long ownerId, InvoiceStatus status);

    @Query(value = """
            select i from Invoice i join fetch i.owner
            where (:status is null or i.status = :status) and (:period is null or i.periodMonth = :period)
            order by i.id desc""",
            countQuery = """
            select count(i) from Invoice i
            where (:status is null or i.status = :status) and (:period is null or i.periodMonth = :period)""")
    Page<Invoice> search(@Param("status") InvoiceStatus status, @Param("period") String period, Pageable pageable);

    List<Invoice> findByStatusInAndDueDateBefore(Collection<InvoiceStatus> statuses, LocalDate date);

    /** BR-50: chủ ngựa có hoá đơn quá hạn từ trước ngày limit (ví dụ quá 30 ngày). */
    boolean existsByOwner_IdAndStatusAndDueDateBefore(Long ownerId, InvoiceStatus status, LocalDate limit);
}
