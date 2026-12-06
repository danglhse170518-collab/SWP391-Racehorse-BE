package com.rtms.entity.enums;

/** Trạng thái lượt đăng ký đua (BR-29). */
public enum RaceEntryStatus {
    WAITING_OWNER("Chờ chủ ngựa duyệt"), CONFIRMED("Đã xác nhận"), DECLINED("Chủ ngựa từ chối"), CANCELED("Đã huỷ");

    private final String displayName;

    RaceEntryStatus(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
