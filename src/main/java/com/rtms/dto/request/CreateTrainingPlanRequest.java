package com.rtms.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Head Trainer lập giáo án từ giáo án mẫu của một giai đoạn (BR-12). Các trường thông số (name đến heavyPct) là
 * tùy chọn: bỏ trống thì sao chép từ mẫu, có giá trị thì ghi đè cho riêng giáo án này.
 */
public record CreateTrainingPlanRequest(
        @NotNull(message = "Vui lòng chọn ngựa.") Long horseId,
        @NotNull(message = "Vui lòng chọn giáo án mẫu.") Integer templateId,
        @NotNull(message = "Vui lòng chọn ngày bắt đầu.") LocalDate startDate,
        @NotNull(message = "Vui lòng chọn ngày kết thúc.") LocalDate endDate,
        @Size(max = 500, message = "Mục tiêu tối đa 500 ký tự.") String goal,
        @Size(max = 100, message = "Tên tối đa 100 ký tự.") String name,
        @Min(value = 0, message = "Tuổi tối thiểu từ 0 đến 30.") @Max(value = 30, message = "Tuổi tối thiểu từ 0 đến 30.") Integer minAgeYears,
        @Min(value = 1, message = "Số buổi mỗi tuần từ 1 đến 14.") @Max(value = 14, message = "Số buổi mỗi tuần từ 1 đến 14.") Integer sessionsPerWeek,
        @Min(value = 200, message = "Cự ly từ 200 đến 5000 m.") @Max(value = 5000, message = "Cự ly từ 200 đến 5000 m.") Integer minDistanceM,
        @Min(value = 200, message = "Cự ly từ 200 đến 5000 m.") @Max(value = 5000, message = "Cự ly từ 200 đến 5000 m.") Integer maxDistanceM,
        @Min(value = 0, message = "Tỷ lệ từ 0 đến 100.") @Max(value = 100, message = "Tỷ lệ từ 0 đến 100.") Integer lightPct,
        @Min(value = 0, message = "Tỷ lệ từ 0 đến 100.") @Max(value = 100, message = "Tỷ lệ từ 0 đến 100.") Integer mediumPct,
        @Min(value = 0, message = "Tỷ lệ từ 0 đến 100.") @Max(value = 100, message = "Tỷ lệ từ 0 đến 100.") Integer heavyPct
) {
    /** Không ghi đè thông số nào: dùng đúng bộ thông số của mẫu. */
    public CreateTrainingPlanRequest(Long horseId, Integer templateId, LocalDate startDate, LocalDate endDate, String goal) {
        this(horseId, templateId, startDate, endDate, goal, null, null, null, null, null, null, null, null);
    }
}
