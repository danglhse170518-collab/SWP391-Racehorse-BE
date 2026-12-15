package com.rtms.dto.request;

import com.rtms.entity.enums.DepartureType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** Club Manager ghi ngựa rời trung tâm (BR-10): loại, ngày rời (hôm nay hoặc trước đó), ghi chú. */
public record RecordDepartureRequest(
        @NotNull(message = "Vui lòng chọn lý do rời trung tâm.") DepartureType type,
        @NotNull(message = "Vui lòng chọn ngày rời.") @PastOrPresent(message = "Ngày rời không được ở tương lai.") LocalDate departureDate,
        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự.") String note
) {}
