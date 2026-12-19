package com.rtms.entity.enums;

/** Loại vật tư (supplies.category). */
public enum SupplyCategory {
    FEED("Thức ăn"), SUPPLEMENT("Thực phẩm bổ sung"), MEDICINE("Thuốc"), TOOL("Dụng cụ");

    private final String displayName;

    SupplyCategory(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    /** Món được đưa vào khẩu phần: thức ăn chính hoặc thực phẩm bổ sung. */
    public boolean isEdible() {
        return this == FEED || this == SUPPLEMENT;
    }
}
