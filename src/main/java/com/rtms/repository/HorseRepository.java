package com.rtms.repository;

import com.rtms.entity.Horse;
import com.rtms.entity.Stall;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface HorseRepository extends JpaRepository<Horse, Long> {
    boolean existsByMicrochipId(String microchipId);

    boolean existsByMicrochipIdAndIdNot(String microchipId, Long id);

    boolean existsByStall(Stall stall);

    Optional<Horse> findFirstByExternalTrueAndRegistrationNoIgnoreCase(String registrationNo);
}
