package com.rtms.entity.enums;

/** Giới tính ngựa (horses.sex). */
public enum HorseSex {
    MALE("Đực"),
    FEMALE("Cái"),
    GELDING("Thiến");

    private final String label;

    HorseSex(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
