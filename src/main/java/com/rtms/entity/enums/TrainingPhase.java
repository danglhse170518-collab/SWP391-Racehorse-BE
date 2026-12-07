package com.rtms.entity.enums;

/** Giai đoạn huấn luyện của giáo án (training_plans.phase, training_plan_templates.phase; BR-12). */
public enum TrainingPhase {
    BASE("Nền tảng"),
    BUILD("Tăng tải"),
    PEAK("Đỉnh cao"),
    TAPER("Giảm tải"),
    RECOVERY("Hồi phục");

    private final String label;

    TrainingPhase(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
