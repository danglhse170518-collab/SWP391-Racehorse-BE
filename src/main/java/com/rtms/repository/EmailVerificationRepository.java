package com.rtms.repository;

import com.rtms.entity.EmailVerification;
import com.rtms.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface EmailVerificationRepository extends JpaRepository<EmailVerification, Long> {
    Optional<EmailVerification> findByUser(User user);

    void deleteByUser(User user);
}
