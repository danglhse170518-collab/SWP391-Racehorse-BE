package com.rtms.repository;

import com.rtms.entity.Horse;
import com.rtms.entity.Stall;
import com.rtms.entity.enums.LifeStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.Collection;
import java.util.List;

public interface HorseRepository extends JpaRepository<Horse, Long>, JpaSpecificationExecutor<Horse> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from Horse h where h.id = :id and h.deleted = false")
    Optional<Horse> findForUpdate(@Param("id") Long id);

    boolean existsByMicrochipId(String microchipId);
    boolean existsByMicrochipIdAndIdNot(String microchipId, Long id);
    boolean existsByStall(Stall stall);
    boolean existsBySireIdOrDamId(Long sireId, Long damId);
    boolean existsByStall_IdAndDeletedFalse(Integer stallId);

    List<Horse> findByTrainer_IdAndLifeStatusInOrderByName(Long trainerId, Collection<LifeStatus> statuses);

    List<Horse> findByVet_IdAndLifeStatusInOrderByName(Long vetId, Collection<LifeStatus> statuses);

    long countByOwner_IdAndLifeStatusIn(Long ownerId, Collection<LifeStatus> statuses);

    /** Ngựa có ô chuồng theo trạng thái vòng đời (Flow 04: sinh việc chăm sóc hằng ngày). */
    @Query("""
            select h from Horse h join fetch h.stall s join fetch s.area left join fetch s.groom
            where h.lifeStatus = :status and h.deleted = false order by h.id""")
    List<Horse> findInStallsByLifeStatus(@Param("status") LifeStatus status);
}
