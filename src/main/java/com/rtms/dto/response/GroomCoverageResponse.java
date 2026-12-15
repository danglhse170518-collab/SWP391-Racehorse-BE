package com.rtms.dto.response;

import com.rtms.entity.GroomCoverage;
import com.rtms.entity.User;
import com.rtms.entity.enums.CoverageMode;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record GroomCoverageResponse(Long id, Long horseId, String horseCode, String horseName, String stallCode,
                                    Long primaryGroomId, String primaryGroomName, Long substituteId,
                                    String substituteName, LocalDate startDate, LocalDate endDate, CoverageMode mode,
                                    String modeLabel, String reason, String approvedByName, Long leaveId,
                                    LocalDateTime createdAt, LocalDateTime endedAt, boolean canceled) {
    public static GroomCoverageResponse from(GroomCoverage c) {
        var h = c.getHorse();
        boolean canceled = c.getEndDate() != null && c.getEndDate().isBefore(c.getStartDate());
        return new GroomCoverageResponse(c.getId(), h.getId(), h.getCode(), h.getName(),
                h.getStall() == null ? null : h.getStall().getCode(), id(c.getPrimaryGroom()), name(c.getPrimaryGroom()),
                id(c.getSubstitute()), name(c.getSubstitute()), c.getStartDate(), c.getEndDate(), c.getMode(),
                c.getMode().label(), c.getReason(), name(c.getApprovedBy()),
                c.getLeave() == null ? null : c.getLeave().getId(), c.getCreatedAt(), c.getEndedAt(), canceled);
    }

    static Long id(User u) {
        return u == null ? null : u.getId();
    }

    static String name(User u) {
        return u == null ? null : u.getFullName();
    }
}
