package com.rtms.entity.enums;

/** Loại giấy tờ đính kèm hồ sơ (admission_documents.doc_type). */
public enum DocumentType {
    REGISTRATION_PAPER("Giấy đăng ký ngựa"),
    OWNERSHIP_PROOF("Giấy chứng nhận sở hữu"),
    VACCINATION_BOOK("Sổ tiêm phòng"),
    OTHER("Giấy tờ khác");

    private final String label;

    DocumentType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
