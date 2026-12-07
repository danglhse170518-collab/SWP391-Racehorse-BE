package com.rtms.dto.request;

import jakarta.validation.constraints.NotNull;

/** Head Trainer giao buổi tập cho một Groom chuẩn bị ngựa. */
public record AssignGroomRequest(@NotNull(message = "Vui lòng chọn Groom.") Long groomId) {}
