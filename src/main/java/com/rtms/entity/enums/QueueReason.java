package com.rtms.entity.enums;

/** Lý do hồ sơ phải chờ (horse_admissions.queue_reason). */
public enum QueueReason {
    NO_STALL("Hết ô chuồng"),
    NO_STAFF("Thiếu nhân sự");

    private final String label;

    QueueReason(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
