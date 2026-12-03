package com.rtms.entity.enums;

/** Loại vật tư (supplies.category). */
public enum SupplyCategory {
    FEED("Thức ăn"), MEDICINE("Thuốc"), TOOL("Dụng cụ");

    private final String displayName;

    SupplyCategory(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
