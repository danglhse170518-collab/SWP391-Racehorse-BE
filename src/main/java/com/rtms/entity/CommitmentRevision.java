package com.rtms.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "admission_commitment_revisions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class CommitmentRevision extends BaseEntity {
    @Column(name = "version_code", nullable = false, unique = true, length = 32, updatable = false)
    private String versionCode;

    @Column(name = "content_json", nullable = false, columnDefinition = "MEDIUMTEXT", updatable = false)
    private String contentJson;

    @Column(name = "published_by", nullable = false, updatable = false)
    private Long publishedBy;
}
