package com.rtms.entity.enums;

/** Nhóm chi phí của ngựa (cost_entries.category, BR-31). */
public enum CostCategory {
    BOARDING("Phí lưu chuồng"), TRAINING("Phí huấn luyện"), FEED("Thức ăn"), MEDICAL("Y tế"),
    ENTRY("Phí đăng ký đua"), SHARED("Vật tư dùng chung");

    private final String displayName;

    CostCategory(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
