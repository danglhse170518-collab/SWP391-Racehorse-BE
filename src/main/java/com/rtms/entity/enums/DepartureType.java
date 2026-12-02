package com.rtms.entity.enums;

/** Lý do ngựa rời trung tâm (horses.departure_type). */
public enum DepartureType {
    RETIRED("Nghỉ"),
    SOLD("Bán"),
    WITHDRAWN("Chủ rút ngựa"),
    DECEASED("Chết");

    private final String label;

    DepartureType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
