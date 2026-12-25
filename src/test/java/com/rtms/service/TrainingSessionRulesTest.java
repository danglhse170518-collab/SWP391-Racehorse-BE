package com.rtms.service;

import com.rtms.entity.Horse;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingPlanTemplate;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.service.TrainingRules.Candidate;
import com.rtms.service.TrainingRules.Limits;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Luật buổi tập (BR-12..BR-15): mỗi scenario trong spec training-sessions là một test, gồm cả các mốc biên. */
class TrainingSessionRulesTest {

    private static final Limits LIMITS = new Limits(20, 2);

    /** Thứ Hai của tuần sau: luôn ở tương lai, và có tuần trước nó để thử luật tải tuần. */
    private final LocalDate monday = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY)).plusWeeks(1);
    private final LocalDate today = LocalDate.now();

    private final TrainingPlanTemplate template = TrainingPlanTemplate.builder().phase(TrainingPhase.BASE).name("Nền tảng")
            .minDistanceM(800).maxDistanceM(1600).lightPct(70).mediumPct(30).heavyPct(0).build();
    private final TrainingPlan plan = TrainingPlan.builder().id(1L).template(template).phase(TrainingPhase.BASE)
            .startDate(monday.minusWeeks(2)).endDate(monday.plusWeeks(4)).status(PlanStatus.ACTIVE).build();
    private final Horse horse = withId(1L, Horse.builder().birthDate(today.minusYears(4)).healthStatus(HealthStatus.ELIGIBLE)
            .lifeStatus(LifeStatus.ACTIVE).build());

    /** Horse.builder() không có id (BaseEntity), nên gán id sau khi build. */
    private static Horse withId(long id, Horse horse) {
        horse.setId(id);
        return horse;
    }

    private long nextId = 100;

    // ---- ngày và cự ly (BR-12) -----------------------------------------------------------------------

    @Test
    void validSessionInsideThePlanPasses() {
        assertThat(run(candidate(monday, 1200, SessionIntensity.LIGHT), List.of())).isEmpty();
    }

    @Test
    void dateBeforePlanStartIsRejected() {
        assertThatThrownBy(() -> run(candidate(plan.getStartDate().minusDays(1), 1200, SessionIntensity.LIGHT), List.of()))
                .isInstanceOf(ApiException.class).hasMessageContaining("trong thời gian của giáo án");
    }

    @Test
    void dateAfterPlanEndIsRejected() {
        assertThatThrownBy(() -> run(candidate(plan.getEndDate().plusDays(1), 1200, SessionIntensity.LIGHT), List.of()))
                .hasMessageContaining("trong thời gian của giáo án");
    }

    @Test
    void planDatesAreInclusive() {
        assertThatCode(() -> run(candidate(plan.getEndDate(), 1200, SessionIntensity.LIGHT), List.of())).doesNotThrowAnyException();
    }

    @Test
    void pastDateIsRejectedEvenInsideThePlan() {
        TrainingPlan running = TrainingPlan.builder().id(2L).template(template).startDate(today.minusDays(10))
                .endDate(today.plusDays(10)).build();
        Candidate c = new Candidate(running, today.minusDays(1), null, 1200, SessionIntensity.LIGHT, null);
        assertThatThrownBy(() -> TrainingRules.check(c, horse, false, List.of(), List.of(), LIMITS, today))
                .hasMessageContaining("ngày đã qua");
    }

    @Test
    void distanceBoundariesAre200And5000() {
        assertThatThrownBy(() -> run(candidate(monday, 199, SessionIntensity.LIGHT), List.of())).hasMessageContaining("200 đến 5000");
        assertThatThrownBy(() -> run(candidate(monday, 150, SessionIntensity.LIGHT), List.of())).hasMessageContaining("200 đến 5000");
        assertThatThrownBy(() -> run(candidate(monday, 5001, SessionIntensity.LIGHT), List.of())).hasMessageContaining("200 đến 5000");
        assertThatThrownBy(() -> run(candidate(monday, 5200, SessionIntensity.LIGHT), List.of())).hasMessageContaining("200 đến 5000");
        assertThatCode(() -> run(candidate(monday, 200, SessionIntensity.LIGHT), List.of())).doesNotThrowAnyException();
        assertThatCode(() -> run(candidate(monday, 5000, SessionIntensity.LIGHT), List.of())).doesNotThrowAnyException();
    }

    // ---- giới hạn trong ngày (BR-15) -----------------------------------------------------------------

    @Test
    void thirdSessionInADayIsRejected() {
        List<TrainingSession> existing = List.of(
                saved(monday, "06:00", 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED),
                saved(monday, "16:00", 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED));
        assertThatThrownBy(() -> run(candidate(monday, 1000, SessionIntensity.LIGHT), existing))
                .hasMessageContaining("tối đa 2 buổi");
    }

    @Test
    void secondSessionInADayIsAccepted() {
        List<TrainingSession> existing = List.of(saved(monday, "06:00", 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED));
        assertThatCode(() -> run(candidate(monday, 1000, SessionIntensity.LIGHT), existing)).doesNotThrowAnyException();
    }

    @Test
    void secondHeavySessionInADayIsRejected() {
        List<TrainingSession> existing = List.of(saved(monday, "06:00", 1000, SessionIntensity.HEAVY, SessionStatus.PLANNED));
        assertThatThrownBy(() -> run(candidate(monday, 1000, SessionIntensity.HEAVY), existing))
                .hasMessageContaining("1 buổi Nặng một ngày");
    }

    @Test
    void canceledSessionsDoNotCountAgainstTheDailyLimit() {
        List<TrainingSession> existing = List.of(
                saved(monday, "06:00", 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED),
                saved(monday, "16:00", 1000, SessionIntensity.LIGHT, SessionStatus.CANCELED));
        assertThatCode(() -> run(candidate(monday, 1000, SessionIntensity.LIGHT), existing)).doesNotThrowAnyException();
    }

    @Test
    void movingASessionIgnoresItselfWhenCounting() {
        TrainingSession self = saved(monday, "06:00", 1000, SessionIntensity.HEAVY, SessionStatus.PLANNED);
        Candidate c = new Candidate(plan, monday, LocalTime.of(7, 0), 1000, SessionIntensity.HEAVY, self.getId());
        assertThatCode(() -> TrainingRules.check(c, horse, false, List.of(self), List.of(self), LIMITS, today)).doesNotThrowAnyException();
    }

    // ---- nghỉ giữa hai buổi Nặng (BR-15) -------------------------------------------------------------

    @Test
    void heavyTheNextDayIsRejectedAndTellsTheEarliestTime() {
        List<TrainingSession> existing = List.of(saved(monday, "08:00", 1000, SessionIntensity.HEAVY, SessionStatus.PLANNED));
        assertThatThrownBy(() -> run(candidate(monday.plusDays(1), LocalTime.of(8, 0), 1000, SessionIntensity.HEAVY), existing))
                .hasMessageContaining("48 giờ")
                .hasMessageContaining("sớm nhất lúc " + TrainingAccess.dateTime(monday.plusDays(2).atTime(8, 0)));
    }

    @Test
    void heavyExactly48HoursLaterIsAccepted() {
        List<TrainingSession> existing = List.of(saved(monday, "08:00", 1000, SessionIntensity.HEAVY, SessionStatus.PLANNED));
        assertThatCode(() -> run(candidate(monday.plusDays(2), LocalTime.of(8, 0), 1000, SessionIntensity.HEAVY), existing))
                .doesNotThrowAnyException();
    }

    @Test
    void heavy47HoursLaterIsRejected() {
        List<TrainingSession> existing = List.of(saved(monday, "08:00", 1000, SessionIntensity.HEAVY, SessionStatus.PLANNED));
        assertThatThrownBy(() -> run(candidate(monday.plusDays(2), LocalTime.of(7, 0), 1000, SessionIntensity.HEAVY), existing))
                .hasMessageContaining("48 giờ");
    }

    @Test
    void aHeavySessionBeforeAnExistingOneIsAlsoChecked() {
        List<TrainingSession> existing = List.of(saved(monday.plusDays(2), "08:00", 1000, SessionIntensity.HEAVY, SessionStatus.PLANNED));
        assertThatThrownBy(() -> run(candidate(monday.plusDays(1), LocalTime.of(8, 0), 1000, SessionIntensity.HEAVY), existing))
                .hasMessageContaining("chậm nhất lúc");
    }

    @Test
    void missingStartTimeCountsAsEightOClock() {
        List<TrainingSession> existing = List.of(saved(monday, null, 1000, SessionIntensity.HEAVY, SessionStatus.PLANNED));
        assertThatCode(() -> run(candidate(monday.plusDays(2), LocalTime.of(8, 0), 1000, SessionIntensity.HEAVY), existing))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> run(candidate(monday.plusDays(2), LocalTime.of(7, 59), 1000, SessionIntensity.HEAVY), existing))
                .hasMessageContaining("48 giờ");
    }

    @Test
    void restRuleOnlyAppliesBetweenHeavySessions() {
        List<TrainingSession> existing = List.of(saved(monday, "08:00", 1000, SessionIntensity.HEAVY, SessionStatus.PLANNED));
        assertThatCode(() -> run(candidate(monday.plusDays(1), LocalTime.of(8, 0), 1000, SessionIntensity.MEDIUM), existing))
                .doesNotThrowAnyException();
    }

    // ---- tải tuần (BR-15) ----------------------------------------------------------------------------

    @Test
    void weeklyIncreaseAboveTwentyPercentIsRejectedWithTheAllowedMaximum() {
        List<TrainingSession> previousWeek = previousWeek(10_000);
        List<TrainingSession> thisWeek = List.of(saved(monday, "06:00", 11_500, SessionIntensity.LIGHT, SessionStatus.PLANNED));
        List<TrainingSession> all = concat(previousWeek, thisWeek);
        assertThatThrownBy(() -> run(candidate(monday.plusDays(2), 1000, SessionIntensity.LIGHT), all))
                .hasMessageContaining("12500 m").hasMessageContaining("12000 m").hasMessageContaining("20%");
    }

    @Test
    void weeklyIncreaseExactlyTwentyPercentIsAccepted() {
        List<TrainingSession> previousWeek = previousWeek(10_000);
        List<TrainingSession> thisWeek = List.of(saved(monday, "06:00", 10_500, SessionIntensity.LIGHT, SessionStatus.PLANNED));
        assertThatCode(() -> run(candidate(monday.plusDays(2), 1500, SessionIntensity.LIGHT), concat(previousWeek, thisWeek)))
                .doesNotThrowAnyException();
    }

    @Test
    void weeklyCheckIsSkippedWhenPreviousWeekIsEmpty() {
        assertThatCode(() -> run(candidate(monday, 5000, SessionIntensity.LIGHT), List.of())).doesNotThrowAnyException();
    }

    @Test
    void canceledSessionsOfPreviousWeekAreNotCounted() {
        List<TrainingSession> previous = List.of(
                saved(monday.minusDays(3), "06:00", 10_000, SessionIntensity.LIGHT, SessionStatus.CANCELED));
        assertThatCode(() -> run(candidate(monday, 5000, SessionIntensity.LIGHT), previous)).doesNotThrowAnyException();
    }

    @Test
    void weekRunsFromMondayToSunday() {
        // Chủ nhật trước thuộc tuần trước; thứ Hai thuộc tuần mới.
        List<TrainingSession> previous = List.of(saved(monday.minusDays(1), "06:00", 4_000, SessionIntensity.LIGHT, SessionStatus.PLANNED));
        assertThatThrownBy(() -> run(candidate(monday, 4_801, SessionIntensity.LIGHT), previous)).hasMessageContaining("tuần");
        assertThatCode(() -> run(candidate(monday, 4_800, SessionIntensity.LIGHT), previous)).doesNotThrowAnyException();
    }

    @Test
    void weeklyLimitComesFromTheSetting() {
        Limits strict = new Limits(0, 2);
        List<TrainingSession> previous = previousWeek(1000);
        assertThatThrownBy(() -> TrainingRules.check(candidate(monday, 1001, SessionIntensity.LIGHT), horse, false, previous,
                List.of(), strict, today)).hasMessageContaining("0%");
    }

    // ---- điều kiện của ngựa (BR-13, BR-14, BR-15) ----------------------------------------------------

    @Test
    void horseUnderTwoCannotTrainHeavy() {
        Horse young = withId(2L, Horse.builder().birthDate(monday.minusYears(1)).healthStatus(HealthStatus.ELIGIBLE).build());
        assertThatThrownBy(() -> TrainingRules.check(candidate(monday, 1200, SessionIntensity.HEAVY), young, false, List.of(),
                List.of(), LIMITS, today)).hasMessageContaining("dưới 2 tuổi");
        assertThatCode(() -> TrainingRules.check(candidate(monday, 1200, SessionIntensity.MEDIUM), young, false, List.of(),
                List.of(), LIMITS, today)).doesNotThrowAnyException();
    }

    @Test
    void horseExactlyTwoOnTheSessionDateMayTrainHeavy() {
        Horse two = withId(3L, Horse.builder().birthDate(monday.minusYears(2)).healthStatus(HealthStatus.ELIGIBLE).build());
        assertThatCode(() -> TrainingRules.check(candidate(monday, 1200, SessionIntensity.HEAVY), two, false, List.of(),
                List.of(), LIMITS, today)).doesNotThrowAnyException();
    }

    @Test
    void unknownBirthDateSkipsTheAgeRule() {
        Horse unknown = withId(4L, Horse.builder().healthStatus(HealthStatus.ELIGIBLE).build());
        assertThatCode(() -> TrainingRules.check(candidate(monday, 1200, SessionIntensity.HEAVY), unknown, false, List.of(),
                List.of(), LIMITS, today)).doesNotThrowAnyException();
    }

    @Test
    void monitoringHorseGetsOnlyLightSessions() {
        Horse monitoring = withId(5L, Horse.builder().birthDate(today.minusYears(4)).healthStatus(HealthStatus.MONITORING).build());
        assertThatThrownBy(() -> TrainingRules.check(candidate(monday, 1200, SessionIntensity.MEDIUM), monitoring, false,
                List.of(), List.of(), LIMITS, today)).hasMessageContaining("chỉ được xếp buổi tập Nhẹ");
        assertThatThrownBy(() -> TrainingRules.check(candidate(monday, 1200, SessionIntensity.HEAVY), monitoring, false,
                List.of(), List.of(), LIMITS, today)).hasMessageContaining("Theo dõi");
        assertThatCode(() -> TrainingRules.check(candidate(monday, 1200, SessionIntensity.LIGHT), monitoring, false,
                List.of(), List.of(), LIMITS, today)).doesNotThrowAnyException();
    }

    @Test
    void lockedHorseGetsNoSessions() {
        assertThatThrownBy(() -> TrainingRules.check(candidate(monday, 1200, SessionIntensity.HEAVY), horse, true, List.of(),
                List.of(), LIMITS, today)).hasMessageContaining("khoá huấn luyện");
        assertThatThrownBy(() -> TrainingRules.check(candidate(monday, 1200, SessionIntensity.MEDIUM), horse, true, List.of(),
                List.of(), LIMITS, today)).hasMessageContaining("khoá huấn luyện");
        assertThatThrownBy(() -> TrainingRules.check(candidate(monday, 1200, SessionIntensity.LIGHT), horse, true, List.of(),
                List.of(), LIMITS, today)).hasMessageContaining("khoá huấn luyện");
    }

    @Test
    void injuredOrQuarantinedHorseGetsNoSessionAtAll() {
        for (HealthStatus status : new HealthStatus[]{HealthStatus.INJURED, HealthStatus.QUARANTINE}) {
            Horse sick = withId(6L, Horse.builder().birthDate(today.minusYears(4)).healthStatus(status).build());
            assertThatThrownBy(() -> TrainingRules.check(candidate(monday, 1200, SessionIntensity.LIGHT), sick, false, List.of(),
                    List.of(), LIMITS, today)).hasMessageContaining(status.label());
        }
    }

    // ---- cảnh báo lệch giáo án mẫu -------------------------------------------------------------------

    @Test
    void distanceAboveTemplateMaximumWarnsButIsAccepted() {
        List<String> warnings = run(candidate(monday, 2000, SessionIntensity.LIGHT), List.of());
        assertThat(warnings).singleElement().satisfies(w -> assertThat(w).contains("2000 m").contains("800-1600"));
    }

    @Test
    void distanceBelowTemplateMinimumWarns() {
        assertThat(run(candidate(monday, 400, SessionIntensity.LIGHT), List.of())).hasSize(1);
    }

    @Test
    void distanceInsideTemplateRangeHasNoWarning() {
        assertThat(run(candidate(monday, 800, SessionIntensity.LIGHT), List.of())).isEmpty();
        assertThat(run(candidate(monday, 1600, SessionIntensity.LIGHT), List.of())).isEmpty();
    }

    @Test
    void mixOutsideTemplateWarnsOnceThePlanHasFiveSessions() {
        List<TrainingSession> four = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            four.add(saved(monday.plusDays(i), "06:00", 1000, SessionIntensity.MEDIUM, SessionStatus.PLANNED));
        }
        // 5 buổi Vừa = 100% Vừa, mẫu chỉ 30%; Nhẹ 0% so với 70%.
        List<String> warnings = TrainingRules.check(candidate(monday.plusDays(5), 1000, SessionIntensity.MEDIUM), horse, false,
                four, four, LIMITS, today);
        assertThat(warnings).anyMatch(w -> w.contains("Vừa") && w.contains("100%")).anyMatch(w -> w.contains("Nhẹ"));
    }

    @Test
    void mixIsNotJudgedBeforeFiveSessions() {
        List<TrainingSession> three = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            three.add(saved(monday.plusDays(i), "06:00", 1000, SessionIntensity.MEDIUM, SessionStatus.PLANNED));
        }
        assertThat(TrainingRules.check(candidate(monday.plusDays(4), 1000, SessionIntensity.MEDIUM), horse, false, three, three,
                LIMITS, today)).isEmpty();
    }

    @Test
    void mixWithinTenPointsHasNoWarning() {
        List<TrainingSession> sessions = new ArrayList<>();
        // 7 Nhẹ + 3 Vừa = 70/30/0, đúng mẫu: buổi thứ 10 là Vừa.
        for (int i = 0; i < 7; i++) sessions.add(saved(monday.plusDays(i % 7), "06:00", 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED));
        for (int i = 0; i < 2; i++) sessions.add(saved(monday.plusDays(7 + i), "06:00", 1000, SessionIntensity.MEDIUM, SessionStatus.PLANNED));
        assertThat(TrainingRules.warnings(candidate(monday.plusDays(9), 1000, SessionIntensity.MEDIUM), sessions)).isEmpty();
    }

    @Test
    void planWithoutTemplateNeverWarns() {
        TrainingPlan free = TrainingPlan.builder().id(9L).startDate(plan.getStartDate()).endDate(plan.getEndDate()).build();
        Candidate c = new Candidate(free, monday, null, 4000, SessionIntensity.HEAVY, null);
        assertThat(TrainingRules.check(c, horse, false, List.of(), List.of(), LIMITS, today)).isEmpty();
    }

    // ---- hỗ trợ ------------------------------------------------------------------------------------

    private List<String> run(Candidate c, List<TrainingSession> horseSessions) {
        return TrainingRules.check(c, horse, false, horseSessions, horseSessions, LIMITS, today);
    }

    private Candidate candidate(LocalDate date, int distance, SessionIntensity intensity) {
        return candidate(date, null, distance, intensity);
    }

    private Candidate candidate(LocalDate date, LocalTime time, int distance, SessionIntensity intensity) {
        return new Candidate(plan, date, time, distance, intensity, null);
    }

    private TrainingSession saved(LocalDate date, String time, int distance, SessionIntensity intensity, SessionStatus status) {
        return TrainingSession.builder().id(nextId++).plan(plan).sessionDate(date)
                .startTime(time == null ? null : LocalTime.parse(time)).distanceM(distance).surface(Surface.TURF)
                .intensity(intensity).status(status).build();
    }

    /** Tuần trước (thứ Hai - chủ nhật) có đúng tổng cự ly này, chia làm các buổi Nhẹ ≤ 2000 m. */
    private List<TrainingSession> previousWeek(int totalDistance) {
        List<TrainingSession> list = new ArrayList<>();
        LocalDate day = monday.minusDays(7);
        int left = totalDistance;
        while (left > 0) {
            int d = Math.min(2000, left);
            list.add(saved(day, "06:00", d, SessionIntensity.LIGHT, SessionStatus.DONE));
            left -= d;
            day = day.plusDays(1);
        }
        return list;
    }

    private static List<TrainingSession> concat(List<TrainingSession> a, List<TrainingSession> b) {
        List<TrainingSession> all = new ArrayList<>(a);
        all.addAll(b);
        return all;
    }
}
