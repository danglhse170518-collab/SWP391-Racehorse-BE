package com.rtms.exception;

import com.rtms.handler.GlobalExceptionHandler;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Business error with a user-facing Vietnamese message (SRS: plain words, no internal codes).
 * Throw it from services; GlobalExceptionHandler turns it into {status, message}.
 */
@Getter
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    /** Mã máy đọc được cho FE phân biệt lỗi cùng status (ví dụ SHIFT_FULL); null ở các lỗi thường. */
    private final String code;
    /** Dữ liệu chi tiết kèm lỗi (ví dụ danh sách xung đột); null ở các lỗi thường. */
    private final Object details;

    public ApiException(HttpStatus status, String message) {
        this(status, null, message);
    }

    public ApiException(HttpStatus status, String code, String message) {
        this(status, code, message, null);
    }

    public ApiException(HttpStatus status, String code, String message, Object details) {
        super(message);
        this.status = status;
        this.code = code;
        this.details = details;
    }

    /** 409 kèm mã lỗi và dữ liệu chi tiết. */
    public static ApiException conflict(String code, String message, Object details) {
        return new ApiException(HttpStatus.CONFLICT, code, message, details);
    }

    /** 409 kèm mã lỗi, ví dụ {@code ApiException.conflict("SHIFT_FULL", "Ca đã đủ ngựa.")} */
    public static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    /** 404, e.g. {@code ApiException.notFound("Không tìm thấy ngựa.")} */
    public static ApiException notFound(String message) {
        return new ApiException(HttpStatus.NOT_FOUND, message);
    }

    /** 400 for a broken business rule. */
    public static ApiException badRequest(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, message);
    }

    /** 400 kèm mã lỗi máy đọc được. */
    public static ApiException badRequest(String code, String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, message);
    }

    /** 409 when the data already exists or the record is in the wrong state. */
    public static ApiException conflict(String message) {
        return new ApiException(HttpStatus.CONFLICT, message);
    }

    /** 403 when the user may not touch this record (e.g. an owner opening another owner's horse). */
    public static ApiException forbidden(String message) {
        return new ApiException(HttpStatus.FORBIDDEN, message);
    }
}
