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

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    /** 404, e.g. {@code ApiException.notFound("Không tìm thấy ngựa.")} */
    public static ApiException notFound(String message) {
        return new ApiException(HttpStatus.NOT_FOUND, message);
    }

    /** 400 for a broken business rule. */
    public static ApiException badRequest(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, message);
    }

    /** 409 when the data already exists or the record is in the wrong state. */
    public static ApiException conflict(String message) {
        return new ApiException(HttpStatus.CONFLICT, message);
    }

    /** 403 when the user may not touch this record (e.g. an owner opening another owner's horse). */
    public static ApiException forbidden(String message) {
        return new ApiException(HttpStatus.FORBIDDEN, message);
    }

    /** 501 for a skeleton method nobody has coded yet, e.g. {@code ApiException.todo("BE2", "Nộp hồ sơ")}. */
    public static ApiException todo(String owner, String feature) {
        return new ApiException(HttpStatus.NOT_IMPLEMENTED, "[" + owner + "] Chức năng chưa làm: " + feature + ".");
    }
}
