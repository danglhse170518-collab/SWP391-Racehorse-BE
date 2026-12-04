package com.rtms.repository;

import com.rtms.entity.Stall;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface StallRepository extends JpaRepository<Stall, Integer> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Stall s where s.id = :id")
    Optional<Stall> findForUpdate(@Param("id") Integer id);

    @Query("""
        select s from Stall s join fetch s.area a left join fetch s.groom
        where s.active = true
          and s.status = com.rtms.entity.enums.StallStatus.AVAILABLE
          and a.medicineStore = false
          and not exists (select h.id from Horse h where h.stall = s and h.deleted = false)
          and not exists (select sa.id from StallAssignment sa where sa.stall = s and sa.movedOutAt is null)
        order by a.name, s.code
        """)
    List<Stall> findAvailableForAdmission();

    /** Cùng quy tắc ô trống cho luồng nhập chuồng và luồng duyệt nhanh. */
    default List<Stall> findAvailable() {
        return findAvailableForAdmission();
    }

    boolean existsByCode(String code);

    /** Số ô chuồng đang hoạt động do người chăm ngựa này phụ trách. */
    long countByGroom_IdAndActiveTrue(Long groomId);
}
