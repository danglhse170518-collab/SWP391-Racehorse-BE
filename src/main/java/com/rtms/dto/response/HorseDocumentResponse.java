package com.rtms.dto.response;

import com.rtms.entity.HorseDocument;
import com.rtms.entity.enums.DocumentType;

import java.time.LocalDateTime;

public record HorseDocumentResponse(
        Long id,
        DocumentType docType,
        String fileUrl,
        String fileName,
        LocalDateTime uploadedAt
) {

    public static HorseDocumentResponse from(HorseDocument d) {
        return new HorseDocumentResponse(d.getId(), d.getDocType(), d.getFileUrl(), d.getFileName(), d.getUploadedAt());
    }
}
