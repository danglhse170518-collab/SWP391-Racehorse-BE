package com.rtms.entity.enums;

import java.time.LocalTime;

public enum ShiftType {
    MORNING(LocalTime.of(8, 0), LocalTime.NOON),
    AFTERNOON(LocalTime.of(13, 0), LocalTime.of(17, 0));

    private final LocalTime start;
    private final LocalTime end;

    ShiftType(LocalTime start, LocalTime end) {
        this.start = start;
        this.end = end;
    }

    /** Ca của một giờ bắt đầu: trước 13:00 là sáng, từ 13:00 là chiều (buổi cũ chỉ có giờ, chưa có ca). */
    public static ShiftType of(LocalTime startTime) {
        return startTime.isBefore(AFTERNOON.start) ? MORNING : AFTERNOON;
    }

    public LocalTime start() { return start; }
    public LocalTime end() { return end; }
}
