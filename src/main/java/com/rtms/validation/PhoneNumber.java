package com.rtms.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.*;

/**
 * Vietnamese phone number: 10 digits starting with 0 (e.g. 0901234567), or +84 followed by 9 digits.
 * Null or blank is accepted; add @NotBlank when the field is required.
 */
@Documented
@Constraint(validatedBy = PhoneNumberValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface PhoneNumber {
    String message() default "Số điện thoại không đúng định dạng.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
