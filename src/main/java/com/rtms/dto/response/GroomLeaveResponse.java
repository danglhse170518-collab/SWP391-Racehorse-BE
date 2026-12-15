package com.rtms.dto.response;

import com.rtms.entity.GroomLeaveRequest;
import com.rtms.entity.enums.CoverageMode;
import com.rtms.entity.enums.GroomLeaveStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Yêu cầu nghỉ; với Manager kèm các ngựa cần người trực thay và các Groom có thể nhận (horses, candidates).
 */
public record GroomLeaveResponse(Long id, Long groomId, String groomName, LocalDate startDate, LocalDate endDate,
                                 String reason, GroomLeaveStatus status, String statusLabel, CoverageMode mode,
                                 String modeLabel, String reviewedByName, LocalDateTime reviewedAt, String reviewNote,
                                 LocalDateTime createdAt, LocalDateTime returnedAt,
                                 List<GroomCoverageResponse> coverages,
                                 List<GroomWorkloadResponse.HorseBrief> horses,
                                 List<GroomWorkloadResponse> candidates) {
    public static GroomLeaveResponse from(GroomLeaveRequest l, List<GroomCoverageResponse> coverages,
                                          List<GroomWorkloadResponse.HorseBrief> horses,
                                          List<GroomWorkloadResponse> candidates) {
        return new GroomLeaveResponse(l.getId(), l.getGroom().getId(), l.getGroom().getFullName(), l.getStartDate(),
                l.getEndDate(), l.getReason(), l.getStatus(), l.getStatus().label(), l.getMode(),
                l.getMode() == null ? null : l.getMode().label(), GroomCoverageResponse.name(l.getReviewedBy()),
                l.getReviewedAt(), l.getReviewNote(), l.getCreatedAt(), l.getReturnedAt(), coverages, horses, candidates);
    }
}
