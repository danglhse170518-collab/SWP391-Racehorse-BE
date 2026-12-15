package com.rtms.entity.enums;

/** Cường độ buổi tập (training_sessions.intensity; BR-12). */
public enum SessionIntensity {
    LIGHT("Nhẹ"),
    MEDIUM("Vừa"),
    HEAVY("Nặng");

    private final String label;

    SessionIntensity(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** Buổi vừa và nặng: phải có chỉ số sinh tồn (BR-16) và bị chặn khi ngựa bị khoá tập (BR-14). */
    public boolean isDemanding() {
        return this != LIGHT;
    }

    /** Buổi cần bác sĩ nhập chỉ số sinh tồn trong 24 giờ: buổi Vừa/Nặng, hoặc mọi buổi của ngựa gói nâng cao. */
    public static boolean needsVitals(SessionIntensity intensity, ServicePackage servicePackage) {
        return intensity.isDemanding() || servicePackage == ServicePackage.ADVANCED;
    }
}
