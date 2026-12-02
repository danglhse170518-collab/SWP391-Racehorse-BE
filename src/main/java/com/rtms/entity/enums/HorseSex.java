package com.rtms.entity.enums;

/** Giới tính ngựa (BR-06). */
public enum HorseSex {
    MALE("Đực"), FEMALE("Cái"), GELDING("Đực thiến");

    private final String label;

    HorseSex(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
