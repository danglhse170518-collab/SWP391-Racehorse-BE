package com.rtms.entity.enums;

/** Trạng thái ô chuồng (stalls.status). Số ô khác CLOSED là sức chứa của trung tâm. */
public enum StallStatus {
    AVAILABLE("Trống"),
    RESERVED("Đã giữ chỗ"),
    OCCUPIED("Có ngựa"),
    MAINTENANCE("Bảo trì"),
    CLOSED("Đóng");

    private final String label;

    StallStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
