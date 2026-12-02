package com.rtms.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** Mã xác minh email khi chủ ngựa đăng ký (email_verifications, BR-52). Mã được lưu dạng băm BCrypt. */
@Entity
@Table(name = "email_verifications")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmailVerification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "code_hash", nullable = false, length = 100)
    private String codeHash;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    /** Số lần nhập sai mã hiện tại. */
    @Builder.Default
    private int attempts = 0;

    /** Số lần gửi lại trong ngày của sentAt. */
    @Column(name = "resend_count")
    @Builder.Default
    private int resendCount = 0;

    @Column(name = "sent_at", nullable = false)
    private LocalDateTime sentAt;

    @Column(name = "verified_at")
    private LocalDateTime verifiedAt;
}
