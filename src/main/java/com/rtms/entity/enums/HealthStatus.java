package com.rtms.entity.enums;

/** Tình trạng sức khoẻ (horses.health_status, medical_records.health_status_after; BR-09). */
public enum HealthStatus {
    ELIGIBLE("Đủ điều kiện"),
    MONITORING("Theo dõi"),
    INJURED("Chấn thương"),
    QUARANTINE("Cách ly");

    private final String label;

    HealthStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
