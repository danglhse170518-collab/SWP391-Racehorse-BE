package com.rtms.dto.request;

import com.rtms.entity.enums.SessionIntensity;
import com.rtms.entity.enums.Surface;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalTime;

/** Thêm hoặc dời một buổi tập trong giáo án (BR-12, BR-15). Cự ly 200-5000 m được kiểm tra trong service. */
public record SaveTrainingSessionRequest(
        @NotNull(message = "Vui lòng chọn ngày tập.") LocalDate sessionDate,
        LocalTime startTime,
        @NotNull(message = "Vui lòng nhập cự ly.") Integer distanceM,
        @Size(max = 100, message = "Khối lượng tối đa 100 ký tự.") String volume,
        @NotNull(message = "Vui lòng chọn mặt sân.") Surface surface,
        @NotNull(message = "Vui lòng chọn cường độ.") SessionIntensity intensity,
        Long groomId
) {}
