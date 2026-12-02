package com.rtms.repository;

import com.rtms.entity.Horse;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface HorseRepository extends JpaRepository<Horse, Long> {
    Optional<Horse> findByMicrochipId(String microchipId);

    boolean existsByMicrochipIdAndIdNot(String microchipId, Long id);

    Optional<Horse> findFirstByExternalTrueAndRegistrationNoIgnoreCase(String registrationNo);

    boolean existsByStall_Id(Integer stallId);
}
