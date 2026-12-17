package com.rtms.dto.response;

import com.rtms.entity.VetShift;
import com.rtms.entity.enums.ShiftType;

import java.time.LocalDate;
import java.time.LocalTime;

public record VetShiftResponse(Long id, Long vetId, String vetName, LocalDate shiftDate, ShiftType shiftType,
                               LocalTime startTime, LocalTime endTime, boolean emergencyOnly) {
    public static VetShiftResponse from(VetShift shift) {
        return new VetShiftResponse(shift.getId(), shift.getVet().getId(), shift.getVet().getFullName(),
                shift.getShiftDate(), shift.getShiftType(), shift.getShiftType().start(), shift.getShiftType().end(),
                shift.getShiftDate().getDayOfWeek() == java.time.DayOfWeek.SUNDAY);
    }
}
