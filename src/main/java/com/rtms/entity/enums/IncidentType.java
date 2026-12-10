package com.rtms.entity.enums;

/** Loại sự cố Groom báo (incidents.incident_type, BR-24). Đau bụng và sốt là khẩn. */
public enum IncidentType {
    OFF_FEED("Bỏ ăn", false),
    COLIC_SIGNS("Dấu hiệu đau bụng", true),
    FEVER("Sốt", true),
    HOOF_SCRATCH("Trầy móng", false),
    LAMENESS("Què chân", false),
    OTHER("Khác", false);

    private final String label;
    private final boolean urgent;

    IncidentType(String label, boolean urgent) {
        this.label = label;
        this.urgent = urgent;
    }

    public String label() {
        return label;
    }

    public boolean urgent() {
        return urgent;
    }
}
