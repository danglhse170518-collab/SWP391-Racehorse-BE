package com.rtms.repository;

import com.rtms.entity.Horse;
import com.rtms.entity.Stall;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.LifeStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface HorseRepository extends JpaRepository<Horse, Long>, JpaSpecificationExecutor<Horse> {
    @Override
    @EntityGraph(attributePaths = {"owner", "stall", "stall.area", "sire", "dam"})
    Page<Horse> findAll(Specification<Horse> spec, Pageable pageable);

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

    // Chỉ ngựa đã có lịch móng của lần nhập hiện tại mới tham gia bộ đếm hằng ngày.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select h from Horse h join h.stall s
            where h.deleted = false and h.lifeStatus = com.rtms.entity.enums.LifeStatus.ACTIVE
              and s.active = true and s.area.medicineStore = false and h.admittedAt < :day
              and exists (select c.id from PreventiveCare c where c.horse = h and c.hoofCheckDay = h.admittedAt)
              and not exists (select d.id from PreventiveCare d where d.horse = h and d.hoofCheckDay = :day)
            order by h.id
            """)
    List<Horse> findMissingDailyHoofChecks(LocalDate day);

    @Query("""
            select h from Horse h join fetch h.stall s
            where h.deleted = false and h.lifeStatus = com.rtms.entity.enums.LifeStatus.ACTIVE
              and s.active = true and s.groom.id = :groomId
            order by s.code, h.id
            """)
    List<Horse> findActiveForGroom(Long groomId);

    @Query("""
            select h from Horse h
            where h.deleted = false and h.lifeStatus = com.rtms.entity.enums.LifeStatus.ACTIVE
              and (h.treatmentFollowUp = true or (h.treatmentFollowUp is null and h.healthStatus in :statuses)
                   or h.trainingLocked = true
                   or exists (select l.id from TrainingLock l where l.horse = h and l.liftedAt is null))
            """)
    Page<Horse> findTreatmentQueue(Collection<HealthStatus> statuses, Pageable pageable);

    boolean existsByMicrochipId(String microchipId);
    boolean existsByMicrochipIdAndIdNot(String microchipId, Long id);
    boolean existsByStall(Stall stall);

    List<Horse> findByStall_IdInAndDeletedFalse(List<Integer> stallIds);

    boolean existsByCode(String code);

    Optional<Horse> findFirstByStall_IdAndDeletedFalse(Integer stallId);
    boolean existsBySireIdOrDamId(Long sireId, Long damId);
    boolean existsByStall_IdAndDeletedFalse(Integer stallId);

    List<Horse> findByTrainer_IdAndLifeStatusInOrderByName(Long trainerId, Collection<LifeStatus> statuses);

    List<Horse> findByVet_IdAndLifeStatusInOrderByName(Long vetId, Collection<LifeStatus> statuses);

    long countByOwner_IdAndLifeStatusIn(Long ownerId, Collection<LifeStatus> statuses);

    long countByTrainer_IdAndLifeStatusIn(Long trainerId, Collection<LifeStatus> statuses);

    long countByVet_IdAndLifeStatusIn(Long vetId, Collection<LifeStatus> statuses);

    List<Horse> findByStall_Area_IdAndLifeStatus(Integer areaId, LifeStatus status);

    /** Ngựa đang chờ chủ chọn gói và thanh toán tháng đầu, đã quá hạn (trước ngày day). */
    @Query("""
            select h from Horse h where h.packageDueDate is not null and h.packageDueDate < :day
              and h.lifeStatus = com.rtms.entity.enums.LifeStatus.ACTIVE order by h.id""")
    List<Horse> findPackageOverdue(@Param("day") java.time.LocalDate day);

    /** Ngựa của chủ đang chờ chọn gói và thanh toán tháng đầu. */
    @Query("""
            select h from Horse h where h.packageDueDate is not null and h.owner.id = :ownerId
              and h.lifeStatus = com.rtms.entity.enums.LifeStatus.ACTIVE order by h.packageDueDate, h.id""")
    List<Horse> findPackageDueOfOwner(@Param("ownerId") Long ownerId);

    /** Ngựa đã nhận vào trung tâm và còn ở đó trong khoảng [from, to] (tính phí gói theo ngày); ngựa chưa trả tháng đầu thì chưa tính. */
    @Query("""
            select h from Horse h where h.admittedAt is not null and h.admittedAt <= :to and h.packageDueDate is null
              and (h.departedAt is null or h.departedAt >= :from)
              and h.lifeStatus in (com.rtms.entity.enums.LifeStatus.ACTIVE, com.rtms.entity.enums.LifeStatus.RETIRED,
                  com.rtms.entity.enums.LifeStatus.SOLD, com.rtms.entity.enums.LifeStatus.WITHDRAWN,
                  com.rtms.entity.enums.LifeStatus.DECEASED)
            order by h.id""")
    List<Horse> findChargeableBetween(@Param("from") java.time.LocalDate from, @Param("to") java.time.LocalDate to);

    /** Ngựa có ô chuồng theo trạng thái vòng đời (Flow 04: sinh việc chăm sóc hằng ngày). */
    @Query("""
            select h from Horse h join fetch h.stall s join fetch s.area left join fetch s.groom
            where h.lifeStatus = :status and h.deleted = false order by h.id""")
    List<Horse> findInStallsByLifeStatus(@Param("status") LifeStatus status);

    /** Ngựa đang ở trung tâm mà Groom là Groom chính (theo hồ sơ ngựa, hoặc theo ô chuồng khi hồ sơ chưa có). */
    @org.springframework.data.jpa.repository.Query("""
            select h from Horse h join h.stall s left join h.groom g left join s.groom sg
            where h.deleted = false and h.lifeStatus = com.rtms.entity.enums.LifeStatus.ACTIVE
              and (g.id = :groomId or (g is null and sg.id = :groomId)) order by h.code""")
    List<Horse> findPrimaryOfGroom(@org.springframework.data.repository.query.Param("groomId") Long groomId);

    /** Ngựa đang ở trung tâm có ô chuồng. */
    @org.springframework.data.jpa.repository.Query("""
            select h from Horse h join fetch h.stall s
            where h.deleted = false and h.lifeStatus = com.rtms.entity.enums.LifeStatus.ACTIVE order by h.code""")
    List<Horse> findActiveWithStall();
}
