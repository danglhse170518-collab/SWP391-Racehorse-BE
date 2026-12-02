package com.rtms.entity.enums;

/** Giống ngựa (horses.breed VARCHAR(50), lưu tên hằng; BR-53). */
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
