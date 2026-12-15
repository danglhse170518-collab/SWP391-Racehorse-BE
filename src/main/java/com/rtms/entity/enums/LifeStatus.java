package com.rtms.entity.enums;

/** Trạng thái vòng đời ngựa (horses.life_status). EXTERNAL: ngựa bố/mẹ ngoài câu lạc bộ (BR-07). */
public enum LifeStatus {
    PENDING_ADMISSION("Chờ nhập chuồng"),
    NOT_ADMITTED("Không được nhận"),
    ACTIVE("Đang ở trung tâm"),
    RETIRED("Đã nghỉ"),
    SOLD("Đã bán"),
    WITHDRAWN("Chủ rút ngựa"),
    DECEASED("Đã chết"),
    UNPAID("Hủy do chưa thanh toán"),
    EXTERNAL("Ngựa ngoài");

    private final String label;

    LifeStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
