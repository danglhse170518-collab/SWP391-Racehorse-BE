package com.rtms.dto.request;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Một cuộc đua ngựa đã chạy trước khi về trung tâm (BR-53). */
public record PreviousRaceRequest(
        @NotBlank(message = "Vui lòng nhập tên cuộc đua.")
        @Size(max = 150, message = "Tên cuộc đua tối đa 150 ký tự.")
        String raceName,

        @NotNull(message = "Vui lòng nhập ngày đua.")
        @PastOrPresent(message = "Ngày đua không được ở tương lai.")
        LocalDate raceDate,

        @Size(max = 150, message = "Tên trường đua tối đa 150 ký tự.")
        String racecourse,

        @Positive(message = "Cự ly phải lớn hơn 0 m.")
        @Max(value = 10000, message = "Cự ly tối đa 10.000 m.")
        Integer distanceM,

        @Min(value = 1, message = "Thứ hạng phải từ 1 trở lên.")
        Integer finishPosition,

        @PositiveOrZero(message = "Tiền thưởng không được âm.")
        @Digits(integer = 14, fraction = 0, message = "Tiền thưởng là số nguyên, tối đa 14 chữ số.")
        BigDecimal prizeAmount
) {}
