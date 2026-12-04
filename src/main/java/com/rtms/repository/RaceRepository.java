package com.rtms.repository;

import com.rtms.entity.Race;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface RaceRepository extends JpaRepository<Race, Long> {

    /** Khoá giải khi đăng ký, để hai HLV bấm cùng lúc không tạo hai lượt cho một ngựa. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Race r where r.id = :id")
    Optional<Race> findForUpdate(@Param("id") Long id);

    @Query("""
            select r from Race r
            where (:from is null or r.raceDate >= :from) and (:to is null or r.raceDate < :to)
            order by r.raceDate, r.id""")
    Page<Race> search(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to, Pageable pageable);
}
