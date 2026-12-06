package com.rtms.entity.enums;

/** Mặt đường chạy của giải đua và buổi tập. */
public enum Surface {
    TURF("Cỏ"), DIRT("Đất"), SYNTHETIC("Nhân tạo"), SAND("Cát");

    private final String displayName;

    Surface(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
