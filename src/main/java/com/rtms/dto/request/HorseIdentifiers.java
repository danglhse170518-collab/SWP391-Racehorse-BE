package com.rtms.dto.request;

final class HorseIdentifiers {
    private HorseIdentifiers() {}

    static String optional(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
