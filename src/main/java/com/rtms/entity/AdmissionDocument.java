package com.rtms.entity;

import com.rtms.entity.enums.DocumentType;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** Ảnh/bản scan giấy tờ đính kèm hồ sơ nhập chuồng (admission_documents). */
@Entity
@Table(name = "admission_documents")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdmissionDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "admission_id", nullable = false)
    private HorseAdmission admission;

    @Enumerated(EnumType.STRING)
    @Column(name = "doc_type", nullable = false, length = 30)
    private DocumentType docType;

    /** URL Cloudinary của file; bản ghi cũ trước khi chuyển sang Cloudinary là đường dẫn tương đối trên ổ đĩa. */
    @Column(name = "file_url", nullable = false, length = 500)
    private String fileUrl;

    /** public_id trên Cloudinary (để xoá file); null với bản ghi cũ lưu trên ổ đĩa. */
    @Column(name = "public_id", length = 255)
    private String publicId;

    @Column(name = "resource_type", length = 10)
    private String resourceType;

    @Column(name = "original_name", length = 255)
    private String originalName;

    @Column(name = "content_type", length = 100)
    private String contentType;

    @Column(name = "uploaded_at", nullable = false)
    private LocalDateTime uploadedAt;
}
