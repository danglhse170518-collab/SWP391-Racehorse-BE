package com.rtms.entity.enums;

/** Thời hạn trực thay Manager chọn. */
public enum CoverageMode {
    DAY("Trong ngày"), UNTIL_DATE("Đến một ngày cụ thể"), UNTIL_RETURN("Đến khi Groom chính quay lại");

    private final String label;

    CoverageMode(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
