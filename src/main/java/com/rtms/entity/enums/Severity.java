package com.rtms.entity.enums;

/** Mức độ chấn thương (medical_records.severity). */
public enum Severity {
    MILD("Nhẹ"),
    MODERATE("Vừa"),
    SEVERE("Nặng");

    private final String label;

    Severity(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
