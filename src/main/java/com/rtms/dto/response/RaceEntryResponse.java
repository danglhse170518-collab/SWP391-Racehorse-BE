package com.rtms.dto.response;

import com.rtms.entity.RaceEntry;
import com.rtms.entity.enums.RaceEntryStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** approveBy: hạn chủ ngựa phải duyệt (chỉ có khi đang chờ duyệt). */
public record RaceEntryResponse(Long id, Long raceId, String raceName, LocalDateTime raceDate, String location,
                                BigDecimal entryFee, Long horseId, String horseCode, String horseName,
                                String ownerName, String registeredByName, LocalDateTime registeredAt,
                                LocalDateTime approveBy, RaceEntryStatus status, String statusName,
                                LocalDateTime ownerDecidedAt, String ownerNote, String cancelReason,
                                LocalDateTime canceledAt, Integer finishPosition, String finishTime,
                                BigDecimal prizeAmount, boolean notFinished, LocalDateTime resultEnteredAt) {

    public static RaceEntryResponse from(RaceEntry e, LocalDateTime approveBy) {
        var race = e.getRace();
        var horse = e.getHorse();
        return new RaceEntryResponse(e.getId(), race.getId(), race.getName(), race.getRaceDate(), race.getLocation(),
                race.getEntryFee(), horse.getId(), horse.getCode(), horse.getName(),
                horse.getOwner() == null ? null : horse.getOwner().getFullName(), e.getRegisteredBy().getFullName(),
                e.getRegisteredAt(), e.getStatus() == RaceEntryStatus.WAITING_OWNER ? approveBy : null, e.getStatus(),
                e.getStatus().getDisplayName(), e.getOwnerDecidedAt(), e.getOwnerNote(), e.getCancelReason(),
                e.getCanceledAt(), e.getFinishPosition(), e.getFinishTime(), e.getPrizeAmount(), e.isNotFinished(),
                e.getResultEnteredAt());
    }
}
