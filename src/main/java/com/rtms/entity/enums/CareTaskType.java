package com.rtms.entity.enums;

/** Loại việc chăm sóc (care_tasks.task_type, BR-26). */
public enum CareTaskType {
    FEEDING("Cho ăn"), CLEANING("Dọn chuồng"), BATHING("Tắm ngựa"), ICE_SOAK("Ngâm đá"), MEDICATION("Cho thuốc");

    private final String displayName;

    CareTaskType(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
