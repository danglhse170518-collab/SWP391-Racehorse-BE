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

    /** Hàng chờ ô chuồng theo thứ tự vào hàng (BR-56). */
    @EntityGraph(attributePaths = {"horse", "horse.owner"})
    List<HorseAdmission> findByStatusOrderByQueuedAtAscIdAsc(AdmissionStatus status);

    long countByStatus(AdmissionStatus status);

    /** Số hồ sơ đứng trước trong hàng chờ. */
    @Query("""
            select count(a) from HorseAdmission a where a.status = com.rtms.entity.enums.AdmissionStatus.WAITING_STALL
              and a.id <> :id and (a.queuedAt < :queuedAt or (a.queuedAt = :queuedAt and a.id < :id))""")
    long countWaitingAhead(@Param("id") Long id, @Param("queuedAt") java.time.LocalDateTime queuedAt);

    Optional<HorseAdmission> findFirstByHorse_IdOrderByIdDesc(Long horseId);

    Optional<HorseAdmission> findFirstByHorse_IdAndStatusNotOrderByIdDesc(Long horseId, AdmissionStatus status);

    @EntityGraph(attributePaths = "documents")
    List<HorseAdmission> findByHorse_Id(Long horseId);

    boolean existsByHorse_IdAndStatusNot(Long horseId, AdmissionStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<HorseAdmission> findTopByHorse_IdOrderByIdDesc(Long horseId);

    @Query("select a.horse.id from HorseAdmission a where a.id = :id")
    Optional<Long> findHorseId(@Param("id") Long id);

    @Query("select a from HorseAdmission a left join a.examRecord e where a.status = :status and a.papersChecked = true and e.approvedForAdmission is null")
    Page<HorseAdmission> waitingForVet(@Param("status") AdmissionStatus status, Pageable pageable);
}
