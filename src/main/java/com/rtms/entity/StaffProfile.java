package com.rtms.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Hồ sơ nhân viên (staff_profiles), quan hệ 1-1 với users: số chứng chỉ hành nghề thú y, chuyên môn, ngày vào làm. */
@Entity
@Table(name = "staff_profiles")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StaffProfile {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    /** Bắt buộc với bác sĩ thú y. */
    @Column(name = "license_number", unique = true, length = 30)
    private String licenseNumber;

    @Column(length = 100)
    private String specialty;

    @Column(name = "experience_years")
    private Integer experienceYears;

    @Column(name = "hired_date")
    private LocalDate hiredDate;

    @Column(name = "deactivated_at")
    private LocalDateTime deactivatedAt;
}
