package com.rtms.dto.request;

import jakarta.validation.constraints.NotNull;

/** Giao hẳn ngựa cho một Groom chính mới. */
public record AssignHorseGroomRequest(@NotNull(message = "Vui lòng chọn Groom.") Long groomId) {}
