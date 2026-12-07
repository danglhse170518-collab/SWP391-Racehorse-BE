package com.rtms.repository;

import com.rtms.entity.PreviousRaceRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PreviousRaceRecordRepository extends JpaRepository<PreviousRaceRecord, Long> {
    List<PreviousRaceRecord> findByHorse_IdOrderByRaceDateDesc(Long horseId);

    void deleteByHorse_Id(Long horseId);
}
