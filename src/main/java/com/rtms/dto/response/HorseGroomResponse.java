package com.rtms.dto.response;

/** Kết quả giao hẳn ngựa cho Groom chính mới. */
public record HorseGroomResponse(Long horseId, String horseCode, String horseName, Long groomId, String groomName,
                                 Long previousGroomId, String previousGroomName, int movedTasks) {}
