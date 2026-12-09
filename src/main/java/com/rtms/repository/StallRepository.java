package com.rtms.repository;

import com.rtms.entity.Stall;
import com.rtms.entity.User;
import com.rtms.entity.enums.StallStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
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

    String AVAILABLE_FOR_ADMISSION = """
        where s.active = true
          and s.status = com.rtms.entity.enums.StallStatus.AVAILABLE
          and a.medicineStore = false
          and not exists (select h.id from Horse h where h.stall = s and h.deleted = false)
          and not exists (select sa.id from StallAssignment sa where sa.stall = s and sa.movedOutAt is null)
        order by a.name, s.code
        """;

    @Query("select s from Stall s join fetch s.area a left join fetch s.groom " + AVAILABLE_FOR_ADMISSION)
    List<Stall> findAvailableForAdmission();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Stall s join s.area a " + AVAILABLE_FOR_ADMISSION)
    List<Stall> lockAvailableForAdmission(Pageable limit);

    /** Cùng quy tắc ô trống cho luồng nhập chuồng và luồng duyệt nhanh. */
    default List<Stall> findAvailable() {
        return findAvailableForAdmission();
    }

    boolean existsByCode(String code);

    Optional<Stall> findByCode(String code);

    @Query("""
            select s from Stall s join fetch s.area a left join fetch s.groom
            where :areaId is null or a.id = :areaId
            order by a.name, s.code
            """)
    List<Stall> findForManagement(Integer areaId);

    /** Số ô chuồng đang hoạt động do người chăm ngựa này phụ trách. */
    long countByGroom_IdAndActiveTrue(Long groomId);

    List<Stall> findByGroom_IdAndStatusNotOrderByCode(Long groomId, StallStatus status);

    /** Các khu có ô chuồng (chưa đóng) do Groom phụ trách (Flow 04). */
    @Query("""
            select distinct s.area.id from Stall s
            where s.groom.id = :groomId and s.status <> com.rtms.entity.enums.StallStatus.CLOSED""")
    List<Integer> findAreaIdsByGroom(@Param("groomId") Long groomId);

    /** Groom đang phụ trách ô chuồng trong một khu (Flow 04: báo tồn kho thấp). */
    @Query("""
            select distinct s.groom from Stall s
            where s.area.id = :areaId and s.status <> com.rtms.entity.enums.StallStatus.CLOSED and s.groom is not null""")
    List<User> findGroomsByArea(@Param("areaId") Integer areaId);
}
