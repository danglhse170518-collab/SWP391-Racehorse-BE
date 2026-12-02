package com.rtms.entity;

import jakarta.persistence.*;
import lombok.*;

/** Quyền có tên, ví dụ HORSE_MANAGE, TRAINING_PLAN_EDIT (permissions). */
@Entity
@Table(name = "permissions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Permission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, unique = true, length = 50)
    private String code;

    @Column(length = 255)
    private String description;
}
