package com.rtms.repository;

import com.rtms.entity.PreviousRaceRecord;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PreviousRaceRecordRepository extends JpaRepository<PreviousRaceRecord, Long> {
}
