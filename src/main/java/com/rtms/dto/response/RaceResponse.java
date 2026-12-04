package com.rtms.dto.response;

import com.rtms.entity.Race;
import com.rtms.entity.enums.Surface;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record RaceResponse(Long id, String name, String organizer, LocalDateTime raceDate, String location,
                           Integer distanceM, Surface surface, String surfaceName, String raceClass, Integer minAge,
                           Integer maxAge, BigDecimal entryFee, LocalDateTime registrationDeadline,
                           boolean registrationOpen) {

    public static RaceResponse from(Race r) {
        return new RaceResponse(r.getId(), r.getName(), r.getOrganizer(), r.getRaceDate(), r.getLocation(),
                r.getDistanceM(), r.getSurface(), r.getSurface().getDisplayName(), r.getRaceClass(), r.getMinAge(),
                r.getMaxAge(), r.getEntryFee(), r.getRegistrationDeadline(),
                LocalDateTime.now().isBefore(r.getRegistrationDeadline()));
    }
}
