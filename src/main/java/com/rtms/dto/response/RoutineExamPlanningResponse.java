package com.rtms.dto.response;

import com.rtms.entity.RoutineExamPlan;
import com.rtms.entity.enums.ShiftType;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public record RoutineExamPlanningResponse(LocalDate today, List<Plan> plans, List<Round> rounds,
                                          List<Area> areas) {
    public record Area(Integer id, String name) {}

    public record Plan(Integer areaId, String areaName, LocalDate startDate, int intervalWeeks,
                       Map<DayOfWeek, ShiftType> shifts) {
        public static Plan from(RoutineExamPlan p) {
            return new Plan(p.getArea().getId(), p.getArea().getName(), p.getStartDate(), p.getIntervalWeeks(),
                    Map.copyOf(p.getShifts()));
        }
    }

    public record Vet(Long id, String name) {}

    public record Round(Long id, Integer areaId, String areaName, LocalDate scheduledFor, ShiftType shiftType,
                        List<Vet> onDuty) {
        public boolean assignedTo(Long vetId) {
            return onDuty.stream().anyMatch(v -> v.id().equals(vetId));
        }
    }
}
