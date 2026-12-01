package com.rtms.common;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** Business error with a user-facing Vietnamese message (SRS: plain words, no internal codes). */
@Getter
public class ApiException extends RuntimeException {

    private final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }
}
