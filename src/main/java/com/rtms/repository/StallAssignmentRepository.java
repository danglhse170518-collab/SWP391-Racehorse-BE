package com.rtms.repository;

import com.rtms.entity.StallAssignment;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StallAssignmentRepository extends JpaRepository<StallAssignment, Long> {
    boolean existsByStall_IdAndMovedOutAtIsNull(Integer stallId);
}
