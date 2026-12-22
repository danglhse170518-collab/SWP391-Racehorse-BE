package com.rtms.repository;

import com.rtms.entity.HorseWithdrawal;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface HorseWithdrawalRepository extends JpaRepository<HorseWithdrawal, Long> {
    // Mọi thao tác ghi đều khóa ngựa trước, kể cả lúc chưa tồn tại yêu cầu.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<HorseWithdrawal> findByHorse_IdAndStatus(Long horseId, HorseWithdrawal.Status status);

    @EntityGraph(attributePaths = {"horse", "owner"})
    @Query("""
            select w from HorseWithdrawal w
            where (:ownerId is null or w.owner.id = :ownerId)
              and (:horseId is null or w.horse.id = :horseId)
              and (:status is null or w.status = :status)
            order by w.withdrawalDate, w.id
            """)
    Page<HorseWithdrawal> search(Long ownerId, Long horseId, HorseWithdrawal.Status status, Pageable pageable);
}
