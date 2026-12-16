package com.rtms.dto.response;

import com.rtms.entity.SessionCancelRequest;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.CancelRequestStatus;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.entity.enums.ShiftType;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Yêu cầu huỷ buổi tập của Groom, kèm tóm tắt buổi và ngựa để xử lý ngay trên danh sách. */
public record SessionCancelRequestResponse(Long id, Long sessionId, LocalDate sessionDate, ShiftType shift,
                                           SessionStatus sessionStatus, Long horseId, String horseCode, String horseName,
                                           Long groomId, String groomName, String reason, CancelRequestStatus status,
                                           String statusLabel, LocalDateTime createdAt, String handledByName,
                                           LocalDateTime handledAt, String handleNote) {
    public static SessionCancelRequestResponse from(SessionCancelRequest r) {
        TrainingSession s = r.getSession();
        var horse = s.getPlan().getHorse();
        return new SessionCancelRequestResponse(r.getId(), s.getId(), s.getSessionDate(), s.getShift(), s.getStatus(),
                horse.getId(), horse.getCode(), horse.getName(), r.getGroom().getId(), r.getGroom().getFullName(),
                r.getReason(), r.getStatus(), r.getStatus().label(), r.getCreatedAt(),
                r.getHandledBy() == null ? null : r.getHandledBy().getFullName(), r.getHandledAt(), r.getHandleNote());
    }
}
