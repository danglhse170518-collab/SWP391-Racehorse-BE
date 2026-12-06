package com.rtms.entity.enums;

/** Bữa ăn trong ngày (diet_items.meal, care_tasks.meal). */
public enum Meal {
    MORNING("Bữa sáng"), NOON("Bữa trưa"), EVENING("Bữa tối");

    private final String displayName;

    Meal(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
