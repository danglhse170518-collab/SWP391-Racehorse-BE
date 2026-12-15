package com.rtms.entity.enums;

/** Lý do ngựa rời trung tâm (horses.departure_type). */
public enum DepartureType {
    RETIRED("Nghỉ"),
    SOLD("Bán"),
    WITHDRAWN("Chủ rút ngựa"),
    DECEASED("Chết"),
    /** Chủ ngựa không chọn gói và thanh toán tháng đầu đúng hạn sau khi được nhận (hệ thống tự hủy). */
    UNPAID("Hủy do chưa thanh toán");

    private final String label;

    DepartureType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
