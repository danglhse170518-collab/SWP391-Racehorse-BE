package com.rtms.entity.enums;

/** Trạng thái hồ sơ nhập chuồng (BR-53). Nhãn tiếng Việt để hiển thị (BR-35). */
public enum AdmissionStatus {
    DRAFT("Nháp"),
    SUBMITTED("Đã nộp, chờ duyệt"),
    RETURNED("Bị trả lại, cần bổ sung"),
    SCHEDULED("Đã hẹn ngày đưa ngựa đến"),
    ADMITTED("Đã nhận vào câu lạc bộ"),
    REJECTED("Bị từ chối");

    private final String label;

    AdmissionStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** Chủ ngựa chỉ sửa được hồ sơ Nháp hoặc Bị trả lại. */
    public boolean editableByOwner() {
        return this == DRAFT || this == RETURNED;
    }
}
