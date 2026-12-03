package com.rtms.repository;

import com.rtms.entity.HorseAdmission;
import com.rtms.entity.enums.AdmissionStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface HorseAdmissionRepository extends JpaRepository<HorseAdmission, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from HorseAdmission a where a.id = :id")
    Optional<HorseAdmission> findForUpdate(@Param("id") Long id);

    @EntityGraph(attributePaths = {"horse"})
    List<HorseAdmission> findByHorse_Owner_IdOrderByIdDesc(Long ownerId);

    @EntityGraph(attributePaths = {"horse", "horse.owner"})
    Page<HorseAdmission> findByStatusIn(Collection<AdmissionStatus> statuses, Pageable pageable);

    boolean existsByHorse_Owner_Id(Long ownerId);
}
