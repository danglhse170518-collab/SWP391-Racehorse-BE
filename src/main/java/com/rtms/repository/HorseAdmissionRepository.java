package com.rtms.repository;

import com.rtms.entity.HorseAdmission;
import com.rtms.entity.enums.AdmissionStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface HorseAdmissionRepository extends JpaRepository<HorseAdmission, Long> {
    List<HorseAdmission> findByHorse_Owner_IdOrderByIdDesc(Long ownerId);

    Page<HorseAdmission> findByStatusIn(Collection<AdmissionStatus> statuses, Pageable pageable);

    /** Hàng chờ khám nhập chuồng: đã hẹn ngày đến, chưa có kết quả khám. */
    Page<HorseAdmission> findByStatusAndExamRecordIsNull(AdmissionStatus status, Pageable pageable);

    boolean existsByHorse_IdAndStatusNot(Long horseId, AdmissionStatus status);
}
