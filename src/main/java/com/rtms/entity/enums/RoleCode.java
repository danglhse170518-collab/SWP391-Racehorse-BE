package com.rtms.entity.enums;

/** The five roles of RTMS (SRS table 01). */
public enum RoleCode {
    CLUB_MANAGER("Quản lý câu lạc bộ"),
    HEAD_TRAINER("Huấn luyện viên trưởng"),
    VETERINARIAN("Bác sĩ thú y"),
    GROOM("Người chăm ngựa"),
    HORSE_OWNER("Chủ ngựa");

    private final String displayName;

    RoleCode(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
