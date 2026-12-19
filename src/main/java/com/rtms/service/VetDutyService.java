package com.rtms.service;

import com.rtms.entity.Incident;
import com.rtms.entity.User;
import com.rtms.entity.VetShift;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.ShiftType;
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
    private final Clock clock;

    LocalDateTime now() {
        return LocalDateTime.now(clock);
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

    private User eligibleResponder(Incident incident, Long actor) {
        User responder = onCall(now(), incident.getHorse().getVet());
        return responder != null && responder.getId().equals(actor) ? responder : null;
    }

    boolean canRespond(Incident incident, Long actor) {
        return eligibleResponder(incident, actor) != null;
    }

    void requireResponder(Incident incident, Long actor) {
        var responder = eligibleResponder(incident, actor);
        if (responder == null) {
            throw ApiException.forbidden("Chỉ bác sĩ trực được tiếp nhận cảnh báo trong ca.");
        }
        incident.setDutyVet(responder);
    }
}
