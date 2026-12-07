package com.rtms.dto.request;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Một cuộc đua ngựa đã chạy trước khi vào trung tâm (BR-53): giải, ngày, trường đua, cự ly, hạng, tiền thưởng. */
public record PreviousRaceRequest(
        @NotBlank(message = "Vui lòng nhập tên giải.") @Size(max = 150, message = "Tên giải tối đa 150 ký tự.") String raceName,
        @NotNull(message = "Vui lòng nhập ngày đua.") @PastOrPresent(message = "Ngày đua không được ở tương lai.") LocalDate raceDate,
        @Size(max = 150, message = "Trường đua tối đa 150 ký tự.") String racecourse,
        @Min(value = 200, message = "Cự ly phải từ 200 m.") @Max(value = 5000, message = "Cự ly tối đa 5.000 m.") Integer distanceM,
        @Min(value = 1, message = "Hạng về đích phải từ 1.") Integer finishPosition,
        @PositiveOrZero(message = "Tiền thưởng không được âm.") BigDecimal prizeAmount
) {}
