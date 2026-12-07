package com.rtms.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** Mã đặt lại mật khẩu gửi qua email (password_reset_codes, BR-04: hiệu lực 30 phút, dùng một lần). */
@Entity
@Table(name = "password_reset_codes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PasswordResetCode {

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

    /** Số lần nhập sai với mã này. */
    @Column(nullable = false)
    @Builder.Default
    private int attempts = 0;

    @Column(name = "sent_at", nullable = false)
    private LocalDateTime sentAt;

    /** Đã dùng để đổi mật khẩu, hoặc bị thay bằng mã mới. */
    @Column(name = "used_at")
    private LocalDateTime usedAt;
}
