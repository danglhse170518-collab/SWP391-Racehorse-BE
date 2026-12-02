package com.rtms.entity.enums;

/** Loại lần khám (medical_records.exam_type). Flow 01 dùng ADMISSION. */
public enum ExamType {
    ADMISSION("Khám nhập chuồng"),
    ROUTINE("Khám định kỳ"),
    INCIDENT("Khám sự cố"),
    FOLLOW_UP("Tái khám");

    private final String label;

    ExamType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
