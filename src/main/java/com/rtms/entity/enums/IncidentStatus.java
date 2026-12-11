package com.rtms.entity.enums;

/** Trạng thái sự cố (incidents.status). */
public enum IncidentStatus {
    OPEN("Mới báo"), IN_PROGRESS("Bác sĩ đang xử lý"), CLOSED("Đã xử lý xong");

    private final String label;

    IncidentStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
