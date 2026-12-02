package com.rtms.entity.enums;

/**
 * Danh sách giống ngựa cố định (BR-53). Lưu vào cột horses.breed VARCHAR(50) bằng tên hằng.
 * Ngựa lai chọn CROSSBRED; độ thuần chủng được thể hiện qua phả hệ (bố, mẹ), không nhập riêng.
 */
public enum HorseBreed {
    THOROUGHBRED("Thuần chủng Anh (Thoroughbred)"),
    ARABIAN("Ả Rập (Arabian)"),
    ANGLO_ARAB("Anh - Ả Rập (Anglo-Arab)"),
    QUARTER_HORSE("Quarter Horse"),
    STANDARDBRED("Standardbred"),
    APPALOOSA("Appaloosa"),
    VIETNAMESE_LOCAL("Ngựa nội Việt Nam"),
    CROSSBRED("Ngựa lai"),
    OTHER("Giống khác");

    private final String label;

    HorseBreed(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
