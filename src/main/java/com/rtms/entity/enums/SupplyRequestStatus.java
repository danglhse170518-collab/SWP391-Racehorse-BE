package com.rtms.entity.enums;

/** Trạng thái phiếu yêu cầu vật tư (BR-28). */
public enum SupplyRequestStatus {
    PENDING("Chờ duyệt"), APPROVED("Đã duyệt"), REJECTED("Bị từ chối"), RECEIVED("Đã nhận hàng");

    private final String displayName;

    SupplyRequestStatus(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
