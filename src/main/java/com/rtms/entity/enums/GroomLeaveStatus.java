package com.rtms.entity.enums;

/** Yêu cầu nghỉ của Groom. */
public enum GroomLeaveStatus {
    PENDING("Chờ duyệt"), APPROVED("Đã duyệt"), REJECTED("Từ chối"), CANCELLED("Đã hủy"), ENDED("Đã quay lại");

    private final String label;

    GroomLeaveStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
