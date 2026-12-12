package com.rtms.repository;

import com.rtms.entity.TrainingLock;
import org.springframework.data.jpa.repository.JpaRepository;

import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface TrainingLockRepository extends JpaRepository<TrainingLock, Long> {

    List<TrainingLock> findByHorse_IdOrderByPlacedAtDescIdDesc(Long horseId);

    boolean existsByHorse_IdAndLiftedAtIsNull(Long horseId);

    List<TrainingLock> findByHorse_IdAndLiftedAtIsNull(Long horseId);

    /** Mọi ngựa đang bị khoá (một truy vấn cho job quét hàng loạt). */
    @Query("select distinct l.horse.id from TrainingLock l where l.liftedAt is null")
    List<Long> openLockedHorseIds();

    /** Lần gỡ khoá gần nhất của ngựa (BR-61: giáo án kế tiếp phải bắt đầu bằng Hồi phục). */
    Optional<TrainingLock> findFirstByHorse_IdAndLiftedAtIsNotNullOrderByLiftedAtDescIdDesc(Long horseId);

    /** Ngựa đang bị hạn chế huấn luyện (cờ khoá, có khoá mở, chấn thương hoặc cách ly) cho bảng tổng quan. */
    @Query("select h from Horse h where h.trainingLocked = true or h.id in :lockedIds "
            + "or h.healthStatus in (com.rtms.entity.enums.HealthStatus.INJURED, com.rtms.entity.enums.HealthStatus.QUARANTINE) "
            + "order by h.name")
    List<com.rtms.entity.Horse> findRestrictedHorses(@org.springframework.data.repository.query.Param("lockedIds") java.util.Collection<Long> lockedIds);
}
