package com.rtms.repository;

import com.rtms.entity.OwnerProfile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OwnerProfileRepository extends JpaRepository<OwnerProfile, Long> {
    boolean existsByCitizenIdAndUserIdNot(String citizenId, Long userId);
}
