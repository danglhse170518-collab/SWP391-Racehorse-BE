package com.rtms.service;

import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.repository.VetShiftRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.time.*;
import java.util.Comparator;

@Service
@RequiredArgsConstructor
public class VetDutyService {
    private final VetShiftRepository shifts;

    LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh"));
    }

    static ShiftType slot(LocalTime time) {
        for (var shift : ShiftType.values()) {
            if (!time.isBefore(shift.start()) && time.isBefore(shift.end())) return shift;
        }
        return null;
    }

    User onCall(LocalDateTime time, User primary) {
        var shift = slot(time.toLocalTime());
        if (shift == null) return null;
        return shifts.findByShiftDateAndShiftTypeAndVet_ActiveTrue(time.toLocalDate(), shift).stream()
                .map(VetShift::getVet)
                .filter(v -> v.getRole().getCode() == RoleCode.VETERINARIAN && !v.isLocked(time))
                .min(Comparator.comparing((User v) -> primary == null || !v.getId().equals(primary.getId()))
                        .thenComparing(User::getId)).orElse(null);
    }

    void requireResponder(Incident incident, Long actor) {
        var responder = onCall(now(), incident.getHorse().getVet());
        if (responder != null && !responder.getId().equals(actor)) {
            throw ApiException.forbidden("Chỉ bác sĩ trực được tiếp nhận cảnh báo trong ca.");
        }
        if (responder != null) incident.setDutyVet(responder);
    }
}
