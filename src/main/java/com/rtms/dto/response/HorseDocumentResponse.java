package com.rtms.dto.response;

import com.rtms.entity.AdmissionDocument;
import com.rtms.entity.HorseDocument;
import com.rtms.entity.enums.DocumentType;

import java.time.LocalDateTime;

public record HorseDocumentResponse(
        Long id,
        DocumentType docType,
        String fileUrl,
        String fileName,
        LocalDateTime uploadedAt,
        Source source,
        Long admissionId
) {
    public enum Source { HORSE, ADMISSION }

    public static HorseDocumentResponse from(HorseDocument d) {
        String url = "/api/horses/" + d.getHorse().getId() + "/documents/" + d.getId() + "/file";
        return new HorseDocumentResponse(d.getId(), d.getDocType(), url, d.getFileName(), d.getUploadedAt(),
                Source.HORSE, null);
    }

    public static HorseDocumentResponse from(AdmissionDocument d) {
        Long admissionId = d.getAdmission().getId();
        String url = "/api/admissions/" + admissionId + "/documents/" + d.getId() + "/file";
        return new HorseDocumentResponse(d.getId(), d.getDocType(), url, d.getOriginalName(), d.getUploadedAt(),
                Source.ADMISSION, admissionId);
    }
}
