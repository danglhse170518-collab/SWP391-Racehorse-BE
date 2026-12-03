package com.rtms.repository;

import com.rtms.entity.Horse;
import com.rtms.entity.Stall;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface HorseRepository extends JpaRepository<Horse, Long>, JpaSpecificationExecutor<Horse> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from Horse h where h.id = :id and h.deleted = false")
    Optional<Horse> findForUpdate(@Param("id") Long id);

    boolean existsByMicrochipId(String microchipId);
    boolean existsByMicrochipIdAndIdNot(String microchipId, Long id);
    boolean existsByStall(Stall stall);
    boolean existsBySireIdOrDamId(Long sireId, Long damId);
    boolean existsByStall_IdAndDeletedFalse(Integer stallId);
    Optional<Horse> findFirstByExternalTrueAndRegistrationNoIgnoreCase(String registrationNo);
}
