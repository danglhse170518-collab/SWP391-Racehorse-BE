package com.rtms.dto.request;

import com.rtms.entity.enums.Surface;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Club Manager thêm hoặc sửa giải đua. */
public record SaveRaceRequest(
        @NotBlank(message = "Vui lòng nhập tên giải.") @Size(max = 150, message = "Tên giải tối đa 150 ký tự.") String name,
        @Size(max = 150, message = "Đơn vị tổ chức tối đa 150 ký tự.") String organizer,
        @NotNull(message = "Vui lòng chọn ngày giờ đua.") LocalDateTime raceDate,
        @NotBlank(message = "Vui lòng nhập địa điểm.") @Size(max = 200, message = "Địa điểm tối đa 200 ký tự.") String location,
        @NotNull(message = "Vui lòng nhập cự ly.") @Positive(message = "Cự ly phải lớn hơn 0.")
        @Max(value = 10000, message = "Cự ly tối đa 10.000 m.") Integer distanceM,
        @NotNull(message = "Vui lòng chọn mặt đường.") Surface surface,
        @Size(max = 20, message = "Hạng tối đa 20 ký tự.") String raceClass,
        @Min(value = 1, message = "Tuổi tối thiểu phải từ 1.") @Max(value = 30, message = "Tuổi tối đa là 30.") Integer minAge,
        @Min(value = 1, message = "Tuổi tối đa phải từ 1.") @Max(value = 30, message = "Tuổi tối đa là 30.") Integer maxAge,
        @NotNull(message = "Vui lòng nhập lệ phí.") @PositiveOrZero(message = "Lệ phí không được âm.") BigDecimal entryFee,
        @NotNull(message = "Vui lòng chọn hạn đăng ký.") LocalDateTime registrationDeadline
) {}
