package com.rtms.dto.request;

import com.rtms.entity.enums.SessionIntensity;
import com.rtms.entity.enums.ShiftType;
import com.rtms.entity.enums.Surface;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** Thêm hoặc dời một buổi tập trong giáo án (BR-12, BR-15). Đặt theo ca (MORNING 08:00-12:00, AFTERNOON 13:00-17:00), không nhận giờ tự do. Cự ly 200-5000 m được kiểm tra trong service. workoutType (ENDURANCE, SPEED, TRIAL) tùy chọn; khối lượng chỉ là mô tả, thiếu workoutType thì tách tiền tố "MÃ | " của client cũ. groomId không còn dùng: Groom do hệ thống tự lấy theo ngày tập (giữ trường để FE cũ không lỗi). */
public record SaveTrainingSessionRequest(
        @NotNull(message = "Vui lòng chọn ngày tập.") LocalDate sessionDate,
        @NotNull(message = "Vui lòng chọn ca tập (MORNING hoặc AFTERNOON).") ShiftType shift,
        @NotNull(message = "Vui lòng nhập cự ly.") Integer distanceM,
        @Size(max = 100, message = "Khối lượng tối đa 100 ký tự.") String volume,
        @NotNull(message = "Vui lòng chọn mặt sân.") Surface surface,
        @NotNull(message = "Vui lòng chọn cường độ.") SessionIntensity intensity,
        @Deprecated(forRemoval = true) Long groomId,
        com.rtms.entity.enums.WorkoutType workoutType
) {
    /** Dạng cũ chưa có loại bài: loại bài lấy từ tiền tố "MÃ | " của khối lượng nếu có. */
    public SaveTrainingSessionRequest(LocalDate sessionDate, ShiftType shift, Integer distanceM, String volume,
                                      Surface surface, SessionIntensity intensity, Long groomId) {
        this(sessionDate, shift, distanceM, volume, surface, intensity, groomId, null);
    }
}
