package com.rtms.entity.enums;

/** Trạng thái yêu cầu huỷ buổi tập do Groom gửi. EXPIRED: buổi đã bắt đầu, bị huỷ hoặc bỏ lỡ khi yêu cầu còn chờ. */
public enum CancelRequestStatus {
    PENDING("Chờ xử lý"),
    APPROVED("Đã duyệt"),
    REJECTED("Đã từ chối"),
    EXPIRED("Hết hiệu lực");

    private final String label;

    CancelRequestStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
