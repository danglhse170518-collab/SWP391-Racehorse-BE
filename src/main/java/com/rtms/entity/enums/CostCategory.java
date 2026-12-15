package com.rtms.entity.enums;

/** Nhóm chi phí của ngựa (cost_entries.category, BR-31). */
public enum CostCategory {
    BOARDING("Phí lưu chuồng"), TRAINING("Phí huấn luyện"), FEED("Thức ăn"), MEDICAL("Y tế"),
    ENTRY("Phí đăng ký đua"), SHARED("Vật tư dùng chung");

    private final String displayName;

    CostCategory(String displayName) {
        this.displayName = displayName;
    }

    /**
     * Trọn gói: hoá đơn chủ ngựa chỉ gồm phí gói (ghi ở TRAINING, sourceType PACKAGE_FEE) và phí đăng ký đua.
     * Thức ăn, thuốc, phí khám, vật tư dùng chung vẫn được ghi để theo dõi chi phí nội bộ nhưng không thu chủ ngựa.
     */
    public boolean billedUnderPackage() {
        return this == TRAINING || this == ENTRY;
    }

    public String getDisplayName() {
        return displayName;
    }
}
