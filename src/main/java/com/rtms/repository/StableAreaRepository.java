package com.rtms.repository;

import com.rtms.entity.StableArea;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface StableAreaRepository extends JpaRepository<StableArea, Integer> {
    List<StableArea> findAllByMedicineStoreFalseOrderByNameAsc();

    Optional<StableArea> findByName(String name);

    Optional<StableArea> findFirstByMedicineStoreTrue();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from StableArea a where a.medicineStore = false order by a.id")
    List<StableArea> lockHorseAreas();
}
