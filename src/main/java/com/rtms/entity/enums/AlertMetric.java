package com.rtms.entity.enums;

/** Chỉ số vượt ngưỡng (threshold_alerts.metric; BR-17). */
public enum AlertMetric {
    HEART_RATE("Nhịp tim", "bpm"),
    TEMPERATURE("Thân nhiệt", "°C");

    private final String label;
    private final String unit;

    AlertMetric(String label, String unit) {
        this.label = label;
        this.unit = unit;
    }

    public String label() {
        return label;
    }

    public String unit() {
        return unit;
    }
}
