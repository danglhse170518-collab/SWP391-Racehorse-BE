package com.rtms.entity.enums;

/** Trạng thái giáo án (training_plans.status). */
public enum PlanStatus {
    ACTIVE("Đang áp dụng"),
    CLOSED("Đã đóng"),
    DELETED("Đã xóa");

    private final String label;

    PlanStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
