package com.rtms.entity.enums;

/** Trạng thái việc chăm sóc (care_tasks.status). */
public enum CareTaskStatus {
    PENDING("Chưa làm"), DONE("Đã làm"), MISSED("Bỏ lỡ");

    private final String displayName;

    CareTaskStatus(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
