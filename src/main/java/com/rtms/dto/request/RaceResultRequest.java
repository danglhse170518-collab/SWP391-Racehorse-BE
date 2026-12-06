package com.rtms.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

/** Kết quả chính thức của một lượt đua (BR-30). notFinished = true thì bỏ qua hạng và thời gian. */
public record RaceResultRequest(
        @Min(value = 1, message = "Hạng về đích phải từ 1.") Integer finishPosition,
        @Pattern(regexp = "^\\d{1,2}:\\d{2}(\\.\\d{1,2})?$", message = "Thời gian theo dạng m:ss.SS, ví dụ 1:23.45.")
        String finishTime,
        @PositiveOrZero(message = "Tiền thưởng không được âm.") BigDecimal prizeAmount,
        boolean notFinished
) {}
