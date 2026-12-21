package com.rtms.dto.response;

import com.rtms.entity.Incident;
import com.rtms.entity.IncidentPhoto;

import java.time.LocalDateTime;
import java.util.List;

/** Sự cố trong hộp thư của bác sĩ và danh sách của Groom. */
public record IncidentResponse(Long id, Long horseId, String horseCode, String horseName, String stallCode,
                               Long reportedById, String reportedByName, String type, String typeLabel,
                               String description, boolean urgent, String status, String statusLabel,
                               LocalDateTime reportedAt, List<String> photos, String handledByName,
                               LocalDateTime handledAt, String handlingNote, Long handledById, Long dutyVetId, String dutyVetName,
                               boolean canAcknowledge) {

    public static IncidentResponse from(Incident i) {
        return from(i, false);
    }

    public static IncidentResponse from(Incident i, boolean canAcknowledge) {
        var h = i.getHorse();
        return new IncidentResponse(i.getId(), h.getId(), h.getCode(), h.getName(),
                h.getStall() == null ? null : h.getStall().getCode(),
                i.getReportedBy().getId(), i.getReportedBy().getFullName(),
                i.getIncidentType().name(), i.getIncidentType().label(), i.getDescription(), i.isUrgent(),
                i.getStatus().name(), i.getStatus().label(), i.getReportedAt(),
                i.getPhotos().stream().map(IncidentPhoto::getPhotoUrl).toList(),
                i.getHandledBy() == null ? null : i.getHandledBy().getFullName(), i.getHandledAt(), i.getHandlingNote(),
                i.getHandledBy() == null ? null : i.getHandledBy().getId(),
                i.getDutyVet() == null ? null : i.getDutyVet().getId(),
                i.getDutyVet() == null ? null : i.getDutyVet().getFullName(), canAcknowledge);
    }
}
