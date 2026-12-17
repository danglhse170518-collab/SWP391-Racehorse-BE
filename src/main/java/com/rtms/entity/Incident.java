package com.rtms.entity;

import com.rtms.entity.enums.IncidentStatus;
import com.rtms.entity.enums.IncidentType;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Sự cố Groom báo cho một ngựa (incidents, BR-24): loại, mô tả, khẩn hay không, trạng thái xử lý của bác sĩ. */
@Entity
@Table(name = "incidents", indexes = @Index(name = "ix_incidents_status_reported", columnList = "status, reported_at"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Incident {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false)
    private Horse horse;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reported_by", nullable = false)
    private User reportedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "incident_type", nullable = false, length = 20)
    private IncidentType incidentType;

    @Column(length = 1000)
    private String description;

    @Column(name = "is_urgent", nullable = false)
    private boolean urgent;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private IncidentStatus status = IncidentStatus.OPEN;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "duty_vet_id")
    private User dutyVet;

    @Column(name = "reported_at", nullable = false)
    private LocalDateTime reportedAt;

    /** Bác sĩ nhận xử lý hoặc đóng sự cố. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "handled_by")
    private User handledBy;

    @Column(name = "handled_at")
    private LocalDateTime handledAt;

    @Column(name = "handling_note", length = 1000)
    private String handlingNote;

    @OneToMany(mappedBy = "incident", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    @Builder.Default
    private List<IncidentPhoto> photos = new ArrayList<>();
}
