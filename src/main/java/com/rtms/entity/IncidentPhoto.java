package com.rtms.entity;

import jakarta.persistence.*;
import lombok.*;

/** Ảnh đính kèm sự cố (incident_photos, 1-5 ảnh), lưu trên Cloudinary. */
@Entity
@Table(name = "incident_photos")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class IncidentPhoto {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "incident_id")
    private Incident incident;

    @Column(name = "photo_url", nullable = false, length = 500)
    private String photoUrl;

    @Column(name = "public_id", length = 255)
    private String publicId;
}
