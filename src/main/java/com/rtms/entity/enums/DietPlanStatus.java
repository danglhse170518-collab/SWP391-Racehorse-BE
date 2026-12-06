package com.rtms.entity.enums;

/**
 * Trạng thái khẩu phần (BR-25). APPROVED: đã duyệt, chờ đến ngày áp dụng; ACTIVE: đang áp dụng
 * (mỗi ngựa tối đa một); CLOSED: đã bị khẩu phần mới thay hoặc ngựa rời trung tâm.
 */
public enum DietPlanStatus {
    PROPOSED("Chờ duyệt"), RETURNED("Bị trả lại"), APPROVED("Đã duyệt, chờ áp dụng"),
    ACTIVE("Đang áp dụng"), CLOSED("Đã đóng");

    private final String displayName;

    DietPlanStatus(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
