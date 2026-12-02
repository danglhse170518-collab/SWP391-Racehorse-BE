package com.rtms.repository;

import com.rtms.entity.EmailVerification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface EmailVerificationRepository extends JpaRepository<EmailVerification, Long> {
    Optional<EmailVerification> findTopByUser_IdOrderByIdDesc(Long userId);

    void deleteByUser_Id(Long userId);
}
