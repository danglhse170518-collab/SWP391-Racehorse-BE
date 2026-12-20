package com.rtms.support;

import java.time.DayOfWeek;
import java.time.LocalDate;

/** Trung tâm không nhận lịch khám vào Chủ nhật; test đặt lịch theo ngày thật phải tránh ngày này. */
public final class Workdays {

    private Workdays() {}

    /** Ngày đã cho, hoặc thứ Hai kế tiếp nếu đó là Chủ nhật. */
    public static LocalDate onOrAfter(LocalDate date) {
        return date.getDayOfWeek() == DayOfWeek.SUNDAY ? date.plusDays(1) : date;
    }
}
