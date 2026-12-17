package com.rtms.service;

import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingPlanTemplate;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.*;
import com.rtms.service.TrainingRules.Candidate;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Cảnh báo mềm đọc bộ thông số riêng (snapshot) của giáo án, không đọc mẫu. */
class PlanWarningsTest {

    private final LocalDate monday = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY)).plusWeeks(1);
    private long nextId = 1;

    /** Giáo án có snapshot riêng; mẫu nguồn cố ý khác hẳn để chứng minh rule không đọc mẫu. */
    private TrainingPlan plan() {
        TrainingPlanTemplate shared = TrainingPlanTemplate.builder().name("Mẫu").sessionsPerWeek(14).minDistanceM(200)
                .maxDistanceM(5000).lightPct(0).mediumPct(0).heavyPct(100).build();
        return TrainingPlan.builder().id(1L).template(shared).phase(TrainingPhase.BASE).name("Riêng")
                .sessionsPerWeek(3).minDistanceM(800).maxDistanceM(1600).lightPct(70).mediumPct(30).heavyPct(0)
                .startDate(monday.minusWeeks(1)).endDate(monday.plusWeeks(4)).status(PlanStatus.ACTIVE).build();
    }

    private TrainingSession saved(LocalDate d, int dist, SessionIntensity i, SessionStatus st) {
        return TrainingSession.builder().id(nextId++).sessionDate(d).startTime(LocalTime.of(6, 0)).distanceM(dist)
                .intensity(i).status(st).build();
    }

    private Candidate cand(TrainingPlan p, LocalDate d, int dist, SessionIntensity i, Long exclude) {
        return new Candidate(p, d, LocalTime.of(6, 0), dist, i, exclude);
    }

    @Test
    void distanceUsesThePlanRangeNotTheTemplate() {
        TrainingPlan p = plan();
        assertThat(TrainingRules.warnings(cand(p, monday, 2000, SessionIntensity.LIGHT, null), List.of()))
                .singleElement().satisfies(w -> assertThat(w).contains("800-1600").contains("Riêng"));
        assertThat(TrainingRules.warnings(cand(p, monday, 1000, SessionIntensity.LIGHT, null), List.of())).isEmpty();
    }

    @Test
    void mixUsesThePlanPercentagesAfterFiveSessions() {
        TrainingPlan p = plan();
        List<TrainingSession> four = new ArrayList<>();
        for (int i = 0; i < 4; i++) four.add(saved(monday.plusDays(7 + i), 1000, SessionIntensity.MEDIUM, SessionStatus.PLANNED));
        assertThat(TrainingRules.warnings(cand(p, monday.plusDays(12), 1000, SessionIntensity.MEDIUM, null), four))
                .anyMatch(w -> w.contains("Vừa") && w.contains("100%")).anyMatch(w -> w.contains("Nhẹ"));
        assertThat(TrainingRules.warnings(cand(p, monday.plusDays(12), 1000, SessionIntensity.MEDIUM, null), four.subList(0, 3)))
                .noneMatch(w -> w.contains("Tỷ lệ"));
    }

    @Test
    void weeklyFrequencyWarnsOnlyWhenOverThePlanTarget() {
        TrainingPlan p = plan();
        List<TrainingSession> two = List.of(saved(monday, 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED),
                saved(monday.plusDays(1), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED));
        // buổi thứ 3 trong tuần: đúng mục tiêu 3, không cảnh báo
        assertThat(TrainingRules.warnings(cand(p, monday.plusDays(2), 1000, SessionIntensity.LIGHT, null), two)).isEmpty();
        List<TrainingSession> three = new ArrayList<>(two);
        three.add(saved(monday.plusDays(2), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED));
        // buổi thứ 4: vượt
        assertThat(TrainingRules.warnings(cand(p, monday.plusDays(3), 1000, SessionIntensity.LIGHT, null), three))
                .anyMatch(w -> w.contains("4 buổi") && w.contains("3 buổi mỗi tuần"));
        // tuần khác không bị tính
        assertThat(TrainingRules.warnings(cand(p, monday.plusDays(8), 1000, SessionIntensity.LIGHT, null), three)).isEmpty();
    }

    @Test
    void editingExcludesTheSessionItselfAndCanceledOnes() {
        TrainingPlan p = plan();
        TrainingSession a = saved(monday, 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        TrainingSession b = saved(monday.plusDays(1), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        TrainingSession c = saved(monday.plusDays(2), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        TrainingSession gone = saved(monday.plusDays(3), 1000, SessionIntensity.LIGHT, SessionStatus.CANCELED);
        List<TrainingSession> all = List.of(a, b, c, gone);
        assertThat(TrainingRules.warnings(cand(p, monday.plusDays(2), 1000, SessionIntensity.LIGHT, c.getId()), all)).isEmpty();
        assertThat(TrainingRules.warnings(cand(p, monday.plusDays(4), 2500, SessionIntensity.LIGHT, c.getId()), all))
                .singleElement().satisfies(w -> assertThat(w).contains("2500"));
    }
}
