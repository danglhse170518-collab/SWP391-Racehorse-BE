package com.rtms.repository;

import com.rtms.entity.HorseAdmission;
import com.rtms.entity.enums.AdmissionStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface HorseAdmissionRepository extends JpaRepository<HorseAdmission, Long> {

    @EntityGraph(attributePaths = {"horse"})
    List<HorseAdmission> findByHorse_Owner_IdOrderByIdDesc(Long ownerId);

    @EntityGraph(attributePaths = {"horse", "horse.owner"})
    Page<HorseAdmission> findByStatusIn(Collection<AdmissionStatus> statuses, Pageable pageable);

    boolean existsByHorse_Owner_Id(Long ownerId);
}
