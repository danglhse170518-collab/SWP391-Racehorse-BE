package com.rtms.repository;

import com.rtms.entity.CommitmentRevision;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface CommitmentRevisionRepository extends JpaRepository<CommitmentRevision, Long> {
    Optional<CommitmentRevision> findTopByOrderByIdDesc();
    Optional<CommitmentRevision> findByVersionCode(String versionCode);
}
