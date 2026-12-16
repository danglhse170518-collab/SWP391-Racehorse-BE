package com.rtms.repository;

import com.rtms.entity.ContractSignature;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ContractSignatureRepository extends JpaRepository<ContractSignature, Long> {
    List<ContractSignature> findByVersion_IdOrderBySignedAtAscIdAsc(Long versionId);
}
