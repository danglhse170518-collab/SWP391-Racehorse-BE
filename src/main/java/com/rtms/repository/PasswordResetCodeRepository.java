package com.rtms.repository;

import com.rtms.entity.PasswordResetCode;
import com.rtms.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface PasswordResetCodeRepository extends JpaRepository<PasswordResetCode, Long> {

    Optional<PasswordResetCode> findFirstByUserAndUsedAtIsNullOrderByIdDesc(User user);

    List<PasswordResetCode> findByUserAndUsedAtIsNull(User user);

    Optional<PasswordResetCode> findFirstByUserOrderByIdDesc(User user);

    long countByUserAndSentAtAfter(User user, LocalDateTime after);
}
