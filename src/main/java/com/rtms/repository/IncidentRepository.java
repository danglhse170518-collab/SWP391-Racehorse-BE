package com.rtms.repository;

import com.rtms.entity.Incident;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import java.util.Optional;
import com.rtms.entity.enums.IncidentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IncidentRepository extends JpaRepository<Incident, Long> {

    boolean existsByHorse_IdAndHandledBy_IdAndStatus(Long horseId, Long vetId, IncidentStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Incident i where i.id = :id")
    Optional<Incident> findForUpdate(@Param("id") Long id);

    /** Hộp thư sự cố: chưa xong trước, khẩn trước, mới nhất trước. groomId: chỉ ngựa trong ô của Groom hoặc do Groom báo. */
    @Query(value = """
            select i from Incident i join fetch i.horse h left join fetch h.stall s join fetch i.reportedBy
            where (:status is null or i.status = :status) and (:horseId is null or h.id = :horseId)
              and (:urgent is null or i.urgent = :urgent)
              and (:groomId is null or s.groom.id = :groomId or i.reportedBy.id = :groomId)
            order by case when i.status = com.rtms.entity.enums.IncidentStatus.CLOSED then 1 else 0 end,
                     i.urgent desc, i.reportedAt desc, i.id desc""",
            countQuery = """
            select count(i) from Incident i join i.horse h left join h.stall s
            where (:status is null or i.status = :status) and (:horseId is null or h.id = :horseId)
              and (:urgent is null or i.urgent = :urgent)
              and (:groomId is null or s.groom.id = :groomId or i.reportedBy.id = :groomId)""")
    Page<Incident> search(@Param("status") IncidentStatus status, @Param("horseId") Long horseId,
                          @Param("urgent") Boolean urgent, @Param("groomId") Long groomId, Pageable pageable);

    long countByStatusNot(IncidentStatus status);
}
