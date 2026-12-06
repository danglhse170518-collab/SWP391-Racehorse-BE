package com.rtms.repository;

import com.rtms.entity.StableArea;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StableAreaRepository extends JpaRepository<StableArea, Integer> {
    Optional<StableArea> findByName(String name);

    Optional<StableArea> findFirstByMedicineStoreTrue();
}
