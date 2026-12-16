package com.rtms.entity;

import com.rtms.entity.enums.CancelRequestStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** Groom báo ngựa có vấn đề và xin huỷ một buổi tập; Head Trainer phụ trách duyệt hoặc từ chối. */
@Entity
@Table(name = "session_cancel_requests", indexes = {
        @Index(name = "ix_session_cancel_session", columnList = "session_id, status"),
        @Index(name = "ix_session_cancel_groom", columnList = "groom_id, status")})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SessionCancelRequest {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false)
    private TrainingSession session;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "groom_id", nullable = false)
    private User groom;

    @Column(nullable = false, length = 500)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CancelRequestStatus status;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "handled_by")
    private User handledBy;

    @Column(name = "handled_at")
    private LocalDateTime handledAt;

    @Column(name = "handle_note", length = 500)
    private String handleNote;
}
