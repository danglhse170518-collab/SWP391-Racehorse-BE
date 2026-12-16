package com.rtms.repository;

import com.rtms.entity.ContractVersion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ContractVersionRepository extends JpaRepository<ContractVersion, Long> {
    Optional<ContractVersion> findByContract_IdAndVersionNumber(Long contractId, int versionNumber);
}
