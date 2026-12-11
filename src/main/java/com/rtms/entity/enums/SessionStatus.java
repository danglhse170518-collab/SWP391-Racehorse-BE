package com.rtms.entity.enums;

/** Trạng thái buổi tập (training_sessions.status; BR-18). */
public enum SessionStatus {
    PLANNED("Đã lên lịch"),
    BLOCKED("Tạm chặn"),
    IN_PROGRESS("Đang thực hiện"),
    DONE("Đã tập"),
    CANCELED("Đã huỷ"),
    MISSED("Bỏ lỡ");

    private final String label;

    SessionStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
