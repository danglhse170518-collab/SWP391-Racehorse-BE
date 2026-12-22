package com.rtms.dto.response;

import com.rtms.entity.HorseWithdrawal;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record HorseWithdrawalResponse(Long id, Long horseId, String horseCode, String horseName,
                                      Long ownerId, String ownerName, LocalDateTime requestedAt,
                                      LocalDate withdrawalDate, String reason, HorseWithdrawal.Status status,
                                      boolean readyForHandover, LocalDateTime closedAt, LocalDate departedAt) {
    public static HorseWithdrawalResponse from(HorseWithdrawal request, LocalDate today) {
        var horse = request.getHorse();
        var owner = request.getOwner();
        var status = request.getStatus();
        return new HorseWithdrawalResponse(request.getId(), horse.getId(), horse.getCode(), horse.getName(),
                owner.getId(), owner.getFullName(), request.getRequestedAt(), request.getWithdrawalDate(),
                request.getReason(), status,
                status == HorseWithdrawal.Status.PENDING && !today.isBefore(request.getWithdrawalDate()),
                request.getClosedAt(), status == HorseWithdrawal.Status.COMPLETED ? horse.getDepartedAt() : null);
    }
}
