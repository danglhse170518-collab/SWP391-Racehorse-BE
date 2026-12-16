package com.rtms.repository;

import com.rtms.entity.AdmissionContract;
import com.rtms.entity.enums.ContractStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AdmissionContractRepository extends JpaRepository<AdmissionContract, Long> {
    Optional<AdmissionContract> findByAdmission_Id(Long admissionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from AdmissionContract c where c.id = :id")
    Optional<AdmissionContract> findLockedById(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from AdmissionContract c where c.admission.id = :admissionId")
    Optional<AdmissionContract> findLockedByAdmissionId(@Param("admissionId") Long admissionId);

    Page<AdmissionContract> findByOwner_Id(Long ownerId, Pageable pageable);

    @Query("""
            select c.id from ContractVersion v join v.contract c
            where v.versionNumber = c.currentVersion
              and ((c.status in :unsignedStatuses and (v.terms.endsOn < :today or v.terms.signBy < :today))
                or (c.status = :signedStatus and v.terms.endsOn < :today))
            order by c.id
            """)
    List<Long> expiredCandidateIds(@Param("today") LocalDate today,
                                   @Param("unsignedStatuses") Collection<ContractStatus> unsignedStatuses,
                                   @Param("signedStatus") ContractStatus signedStatus);
}
