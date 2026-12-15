package com.rtms.dto.request;

import java.time.LocalDate;

/** Ngày Groom chính làm lại; trống là hôm nay. */
public record GroomReturnRequest(LocalDate returnDate) {}
