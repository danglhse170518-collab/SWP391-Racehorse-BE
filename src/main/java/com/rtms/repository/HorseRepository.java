package com.rtms.repository;

import com.rtms.entity.Horse;
import com.rtms.entity.Stall;
import com.rtms.entity.enums.HealthStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Collection;
import java.util.Optional;

public interface HorseRepository extends JpaRepository<Horse, Long>, JpaSpecificationExecutor<Horse> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from Horse h where h.id = :id and h.deleted = false")
    Optional<Horse> findForUpdate(@Param("id") Long id);

    @Query("""
            select h from Horse h join fetch h.stall s join fetch s.area a
            where h.deleted = false and h.lifeStatus = com.rtms.entity.enums.LifeStatus.ACTIVE
              and s.active = true and a.medicineStore = false
            order by a.name, s.code, h.id
            """)
    List<Horse> findHorsesInActiveStalls();

    @Query("""
            select h from Horse h
            where h.deleted = false and h.lifeStatus = com.rtms.entity.enums.LifeStatus.ACTIVE
              and (h.treatmentFollowUp = true or (h.treatmentFollowUp is null and h.healthStatus in :statuses))
            """)
    Page<Horse> findTreatmentQueue(Collection<HealthStatus> statuses, Pageable pageable);

    boolean existsByMicrochipId(String microchipId);
    boolean existsByMicrochipIdAndIdNot(String microchipId, Long id);
    boolean existsByStall(Stall stall);
    boolean existsBySireIdOrDamId(Long sireId, Long damId);
    boolean existsByStall_IdAndDeletedFalse(Integer stallId);
}
