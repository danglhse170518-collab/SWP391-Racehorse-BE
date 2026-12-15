package com.rtms.repository;

import com.rtms.entity.GroomLeaveRequest;
import com.rtms.entity.enums.GroomLeaveStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface GroomLeaveRequestRepository extends JpaRepository<GroomLeaveRequest, Long> {
    List<GroomLeaveRequest> findByGroom_IdOrderByStartDateDescIdDesc(Long groomId);

    List<GroomLeaveRequest> findByStatusOrderByStartDateAscIdAsc(GroomLeaveStatus status);

    List<GroomLeaveRequest> findAllByOrderByCreatedAtDescIdDesc();

    /** Yêu cầu của Groom có khoảng nghỉ giao với [from, to] (ngày kết thúc trống là chưa biết ngày quay lại). */
    @Query("""
            select l from GroomLeaveRequest l where l.groom.id = :groomId and l.status in :statuses
              and l.startDate <= :to and (l.endDate is null or l.endDate >= :from)""")
    List<GroomLeaveRequest> findOverlapping(@Param("groomId") Long groomId,
                                            @Param("statuses") Collection<GroomLeaveStatus> statuses,
                                            @Param("from") LocalDate from, @Param("to") LocalDate to);
}
