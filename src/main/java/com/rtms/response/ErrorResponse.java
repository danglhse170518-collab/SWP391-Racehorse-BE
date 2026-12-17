package com.rtms.response;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponse(int status, String message, Map<String, String> errors, LocalDateTime timestamp, String code,
                            Object details) {

    public static ErrorResponse of(int status, String message) {
        return new ErrorResponse(status, message, null, LocalDateTime.now(), null, null);
    }

    public static ErrorResponse of(int status, String message, Map<String, String> errors) {
        return new ErrorResponse(status, message, errors, LocalDateTime.now(), null, null);
    }

    public static ErrorResponse of(int status, String message, String code) {
        return new ErrorResponse(status, message, null, LocalDateTime.now(), code, null);
    }

    /** Lỗi có mã kèm dữ liệu chi tiết cho FE (ví dụ danh sách buổi tập gây xung đột). */
    public static ErrorResponse of(int status, String message, String code, Object details) {
        return new ErrorResponse(status, message, null, LocalDateTime.now(), code, details);
    }
}
