package com.rtms.repository;

import com.rtms.entity.Stall;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StallRepository extends JpaRepository<Stall, Integer> {
    boolean existsByCode(String code);
}
