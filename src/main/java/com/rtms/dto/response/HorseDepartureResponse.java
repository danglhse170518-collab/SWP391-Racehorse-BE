package com.rtms.dto.response;

import java.time.LocalDate;

/** Kết quả ghi ngựa rời trung tâm: những gì đã được giải phóng, huỷ hoặc đóng. */
public record HorseDepartureResponse(Long horseId, String horseName, String lifeStatus, String departureType,
                                     LocalDate departedAt, String freedStall, int canceledSessions, int closedPlans,
                                     int closedDietPlans, int canceledPreventiveCare, int removedCareTasks,
                                     int canceledRaceEntries) {}
