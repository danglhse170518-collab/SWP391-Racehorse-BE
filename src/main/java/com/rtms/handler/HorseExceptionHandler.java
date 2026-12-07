package com.rtms.handler;

import com.rtms.controller.HorseController;
import com.rtms.response.ErrorResponse;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

@RestControllerAdvice(assignableTypes = HorseController.class)
@Order(0)
public class HorseExceptionHandler {

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> conflict(DataIntegrityViolationException ex) {
        return ResponseEntity.status(409)
                .body(ErrorResponse.of(409, "Dữ liệu bị trùng hoặc đang được sử dụng. Vui lòng kiểm tra lại."));
    }

    @ExceptionHandler({MissingServletRequestPartException.class, MissingServletRequestParameterException.class})
    public ResponseEntity<ErrorResponse> missing(Exception ex) {
        return ResponseEntity.badRequest()
                .body(ErrorResponse.of(400, "Vui lòng gửi đủ file và loại giấy tờ."));
    }
}
