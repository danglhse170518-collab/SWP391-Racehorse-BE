package com.rtms.dto.request;

import com.rtms.entity.enums.ShiftType;
import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.LocalDate;

public record ScheduleArrivalRequest(
        @NotNull(message = "Vui lòng chọn ngày ngựa đến.")
        @FutureOrPresent(message = "Ngày ngựa đến không được ở quá khứ.")
        LocalDate arrivalDate,

        /** BR-56: bắt buộc khi còn hồ sơ đứng trước trong hàng chờ; lưu vào audit log. */
        @jakarta.validation.constraints.Size(max = 500, message = "Lý do tối đa 500 ký tự.")
        String skipReason,

        /** Ô chuồng giữ chỗ; để trống = ô trống đầu tiên hệ thống gợi ý (BR-54). */
        @Positive Integer stallId,

        @NotNull(message = "Vui lòng chọn buổi hẹn.")
        ShiftType shiftType,

        /** Bác sĩ khám nhập chuồng. Bỏ trống để chọn tự động theo ca và khối lượng khám. */
        @Positive Long vetId
) {
    public ScheduleArrivalRequest(LocalDate arrivalDate, String skipReason, Integer stallId, ShiftType shiftType) {
        this(arrivalDate, skipReason, stallId, shiftType, null);
    }
}
