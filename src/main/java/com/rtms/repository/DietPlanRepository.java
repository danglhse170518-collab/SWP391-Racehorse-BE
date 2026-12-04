package com.rtms.repository;

import com.rtms.entity.DietPlan;
import com.rtms.entity.enums.DietPlanStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DietPlanRepository extends JpaRepository<DietPlan, Long> {

    /** Mọi khẩu phần đang áp dụng kèm món và vật tư, trong một câu SQL (job sinh việc hằng ngày). */
    @Query("""
            select distinct p from DietPlan p left join fetch p.items i left join fetch i.supply
            where p.status = com.rtms.entity.enums.DietPlanStatus.ACTIVE""")
    List<DietPlan> findAllActiveWithItems();

    Optional<DietPlan> findFirstByHorse_IdAndStatus(Long horseId, DietPlanStatus status);

    List<DietPlan> findByHorse_IdAndStatusIn(Long horseId, Collection<DietPlanStatus> statuses);

    List<DietPlan> findByHorse_IdOrderByIdDesc(Long horseId);

    boolean existsByHorse_IdAndStatus(Long horseId, DietPlanStatus status);

    /** Khẩu phần đã duyệt và đã đến ngày áp dụng. */
    List<DietPlan> findByStatusAndValidFromLessThanEqual(DietPlanStatus status, LocalDate date);

    @Query(value = """
            select p from DietPlan p join fetch p.horse join fetch p.proposedBy
            where (:status is null or p.status = :status) order by p.id desc""",
            countQuery = "select count(p) from DietPlan p where :status is null or p.status = :status")
    Page<DietPlan> search(@Param("status") DietPlanStatus status, Pageable pageable);
}
