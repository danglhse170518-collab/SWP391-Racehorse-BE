package com.rtms.entity.enums;

/** Trạng thái hồ sơ nhập chuồng (horse_admissions.status). */
public enum AdmissionStatus {
    DRAFT("Nháp"),
    SUBMITTED("Đã nộp"),
    RETURNED("Bị trả lại"),
    WAITING_STALL("Chờ ô chuồng"),
    SCHEDULED("Đã hẹn ngày đến"),
    ADMITTED("Đã nhận"),
    REJECTED("Bị từ chối"),
    CANCELLED("Đã huỷ");

    private final String label;

    AdmissionStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
