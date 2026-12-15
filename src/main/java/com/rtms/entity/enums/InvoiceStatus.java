package com.rtms.entity.enums;

/** Trạng thái hoá đơn tháng (invoices.status, BR-47..BR-50). */
public enum InvoiceStatus {
    DRAFT("Nháp"), ISSUED("Đã phát hành"), PARTLY_PAID("Đã trả một phần"), PAID("Đã thanh toán"), OVERDUE("Quá hạn");

    private final String label;

    InvoiceStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
