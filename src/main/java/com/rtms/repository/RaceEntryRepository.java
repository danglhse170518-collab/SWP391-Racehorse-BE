package com.rtms.repository;

import com.rtms.entity.RaceEntry;
import com.rtms.entity.enums.RaceEntryStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;

public interface RaceEntryRepository extends JpaRepository<RaceEntry, Long> {

    boolean existsByRace_IdAndHorse_IdAndStatusIn(Long raceId, Long horseId, Collection<RaceEntryStatus> statuses);

    boolean existsByRace_Id(Long raceId);

    boolean existsByRace_IdAndStatus(Long raceId, RaceEntryStatus status);

    boolean existsByRace_IdAndFinishPositionAndIdNot(Long raceId, Integer finishPosition, Long id);

    @Query("""
            select e from RaceEntry e join fetch e.horse h left join fetch h.owner join fetch e.registeredBy
            where e.race.id = :raceId and e.status in :statuses order by e.id""")
    List<RaceEntry> findOfRace(@Param("raceId") Long raceId, @Param("statuses") Collection<RaceEntryStatus> statuses);

    @Query(value = """
            select e from RaceEntry e join fetch e.race r join fetch e.horse h left join fetch h.owner
            join fetch e.registeredBy
            where (:raceId is null or r.id = :raceId) and (:horseId is null or h.id = :horseId)
              and (:ownerId is null or h.owner.id = :ownerId) and (:status is null or e.status = :status)
            order by r.raceDate desc, e.id desc""",
            countQuery = """
            select count(e) from RaceEntry e
            where (:raceId is null or e.race.id = :raceId) and (:horseId is null or e.horse.id = :horseId)
              and (:ownerId is null or e.horse.owner.id = :ownerId) and (:status is null or e.status = :status)""")
    Page<RaceEntry> search(@Param("raceId") Long raceId, @Param("horseId") Long horseId,
                           @Param("ownerId") Long ownerId, @Param("status") RaceEntryStatus status,
                           Pageable pageable);

    /** Lượt chờ chủ ngựa đã quá 48 giờ hoặc quá hạn đăng ký của giải. */
    @Query("""
            select e from RaceEntry e join fetch e.race r join fetch e.horse h left join fetch h.owner
            where e.status = com.rtms.entity.enums.RaceEntryStatus.WAITING_OWNER
              and (e.registeredAt <= :registeredBefore or r.registrationDeadline <= :now)""")
    List<RaceEntry> findWaitingExpired(@Param("registeredBefore") LocalDateTime registeredBefore,
                                       @Param("now") LocalDateTime now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from RaceEntry e where e.id = :id")
    Optional<RaceEntry> lockById(Long id);

    /** Lượt còn hiệu lực của ngựa ở các giải chưa diễn ra. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select e from RaceEntry e join fetch e.race r
            where e.horse.id = :horseId and e.status in :statuses and r.raceDate > :now""")
    List<RaceEntry> findUpcomingOfHorse(@Param("horseId") Long horseId,
                                        @Param("statuses") Collection<RaceEntryStatus> statuses,
                                        @Param("now") LocalDateTime now);

    /** Số lượt đua còn hiệu lực của ngựa có ngày đua trong [from, to), không tính lượt ignoreId. */
    @Query("""
            select count(e) from RaceEntry e join e.race r
            where e.horse.id = :horseId and e.status in :statuses and r.raceDate >= :from and r.raceDate < :to
              and (:ignoreId is null or e.id <> :ignoreId)""")
    long countOfHorseBetween(@Param("horseId") Long horseId, @Param("statuses") Collection<RaceEntryStatus> statuses,
                             @Param("from") LocalDateTime from, @Param("to") LocalDateTime to, @Param("ignoreId") Long ignoreId);

    /** Kết quả đã nhập của ngựa, mới nhất trước. */
    @Query("""
            select e from RaceEntry e join fetch e.race r
            where e.horse.id = :horseId and e.resultEnteredAt is not null order by r.raceDate desc""")
    List<RaceEntry> findResultsOfHorse(@Param("horseId") Long horseId);
}
