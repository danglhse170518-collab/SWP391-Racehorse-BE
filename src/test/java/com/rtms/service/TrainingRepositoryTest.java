package com.rtms.service;

import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Nhóm 2 của change training-plan-flow02: entity khớp ERD, các query của repository, seed giáo án mẫu. */
class TrainingRepositoryTest extends TrainingTestBase {

    @Autowired TrainingTemplateSeeder seeder;

    // ---- seed giáo án mẫu --------------------------------------------------------------------------

    @Test
    void freshSystemHasNineActiveTemplatesForTwoPackages() {
        List<TrainingPlanTemplate> all = templates.findByActiveTrueOrderByIdAsc();
        assertThat(all).hasSize(9);
        assertThat(all).filteredOn(t -> t.getServicePackage() == com.rtms.entity.enums.ServicePackage.BASIC).hasSize(4);
        assertThat(all).filteredOn(t -> t.getServicePackage() == com.rtms.entity.enums.ServicePackage.ADVANCED).hasSize(5);
        assertThat(all).filteredOn(TrainingPlanTemplate::isRecovery).hasSize(2);
        assertThat(all).allSatisfy(t -> {
            assertThat(t.getLightPct() + t.getMediumPct() + t.getHeavyPct()).isEqualTo(100);
            assertThat(t.getMaxDistanceM()).isGreaterThanOrEqualTo(t.getMinDistanceM());
            assertThat(t.getMinDistanceM()).isGreaterThanOrEqualTo(200);
            assertThat(t.getMaxDistanceM()).isLessThanOrEqualTo(5000);
        });
    }

    @Test
    void runningTheSeederAgainDoesNotDuplicate() throws Exception {
        seeder.run(null);
        assertThat(templates.count()).isEqualTo(9);
    }

    // ---- entity khớp ERD ---------------------------------------------------------------------------

    @Test
    void sessionKeepsRatingEvaluationAndVideosThroughTheMapping() {
        TrainingPlan plan = plan(horse, TrainingPhase.BASE, LocalDate.now(), LocalDate.now().plusDays(30));
        TrainingSession s = session(plan, LocalDate.now(), LocalTime.of(6, 30), 1600, SessionIntensity.MEDIUM, SessionStatus.DONE);
        s.setRating(5);
        s.setTrainerComment("Tốt");
        s.setCompletedAt(LocalDateTime.now());
        s.getVideos().add(SessionVideo.builder().session(s).videoUrl("https://video.test/1").build());
        sessions.saveAndFlush(s);

        TrainingSession loaded = sessions.findById(s.getId()).orElseThrow();
        assertThat(loaded.getRating()).isEqualTo(5);
        assertThat(loaded.getVideos()).singleElement().satisfies(v -> assertThat(v.getVideoUrl()).isEqualTo("https://video.test/1"));
        assertThat(plans.findById(plan.getId()).orElseThrow().getCreatedAt()).isNotNull();
    }

    @Test
    void alertStoresValueAndThresholdColumns() {
        ThresholdAlert a = alert(horse, AlertMetric.HEART_RATE, "230", "220");
        alerts.flush();
        ThresholdAlert loaded = alerts.findById(a.getId()).orElseThrow();
        assertThat(loaded.getValue()).isEqualByComparingTo("230");
        assertThat(loaded.getThreshold()).isEqualByComparingTo("220");
        assertThat(loaded.getVitalSign().getSession()).isNotNull();
    }

    // ---- query của giáo án -------------------------------------------------------------------------

    @Test
    void overlapDetectionOnlyLooksAtActivePlansOfThatHorse() {
        LocalDate today = LocalDate.now();
        TrainingPlan active = plan(horse, TrainingPhase.BASE, today, today.plusDays(10));
        assertThat(plans.existsActiveOverlapping(horse.getId(), today.plusDays(10), today.plusDays(20))).isTrue();
        assertThat(plans.existsActiveOverlapping(horse.getId(), today.plusDays(11), today.plusDays(20))).isFalse();

        active.setStatus(PlanStatus.CLOSED);
        plans.saveAndFlush(active);
        assertThat(plans.existsActiveOverlapping(horse.getId(), today, today.plusDays(10))).isFalse();

        Horse other = horse("HF2002", "Bão Tố", 5, HealthStatus.ELIGIBLE);
        plan(other, TrainingPhase.BASE, today, today.plusDays(10));
        assertThat(plans.existsActiveOverlapping(horse.getId(), today, today.plusDays(10))).isFalse();
    }

    @Test
    void coveredHorsesAreThoseWithAnActivePlanOnThatDay() {
        LocalDate today = LocalDate.now();
        plan(horse, TrainingPhase.BASE, today.minusDays(5), today);
        Horse expired = horse("HF2003", "Hết Hạn", 4, HealthStatus.ELIGIBLE);
        plan(expired, TrainingPhase.BASE, today.minusDays(10), today.minusDays(1));

        assertThat(plans.horseIdsCoveredOn(today)).contains(horse.getId()).doesNotContain(expired.getId());
    }

    @Test
    void searchFiltersAndPaginates() {
        LocalDate today = LocalDate.now();
        plan(horse, TrainingPhase.BASE, today, today.plusDays(10));
        Horse other = horse("HF2004", "Mây Trắng", 4, HealthStatus.ELIGIBLE);
        plan(other, TrainingPhase.PEAK, today, today.plusDays(10));

        assertThat(plans.search(horse.getId(), null, null, null, PageRequest.of(0, 10), today).getTotalElements()).isEqualTo(1);
        assertThat(plans.search(null, trainer.getId(), TrainingPhase.PEAK, PlanStatus.ACTIVE, PageRequest.of(0, 10), today).getContent())
                .singleElement().satisfies(p -> assertThat(p.getHorse().getId()).isEqualTo(other.getId()));
        assertThat(plans.search(null, null, null, null, PageRequest.of(0, 1), today).getContent()).hasSize(1);
    }

    @Test
    void latestPlanOfHorseIsTheNewestCreated() {
        LocalDate today = LocalDate.now();
        plan(horse, TrainingPhase.BASE, today.minusDays(30), today.minusDays(20));
        TrainingPlan newest = plan(horse, TrainingPhase.BUILD, today, today.plusDays(10));
        assertThat(plans.findFirstByHorse_IdAndStatusNotOrderByCreatedAtDescIdDesc(horse.getId(), PlanStatus.DELETED))
                .get().extracting(TrainingPlan::getId).isEqualTo(newest.getId());
    }

    // ---- query của buổi tập ------------------------------------------------------------------------

    @Test
    void sessionsOfHorseAreFilteredByDateRangeAndStatus() {
        LocalDate today = LocalDate.now();
        TrainingPlan plan = plan(horse, TrainingPhase.BASE, today, today.plusDays(30));
        TrainingSession planned = session(plan, today, null, 1200, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        session(plan, today, null, 1200, SessionIntensity.LIGHT, SessionStatus.CANCELED);
        session(plan, today.plusDays(5), null, 1200, SessionIntensity.LIGHT, SessionStatus.PLANNED);

        List<TrainingSession> found = sessions.findOfHorse(horse.getId(), today, today.plusDays(1),
                EnumSet.of(SessionStatus.PLANNED, SessionStatus.DONE));
        assertThat(found).extracting(TrainingSession::getId).containsExactly(planned.getId());
    }

    @Test
    void futureDemandingFindsEveryOpenFutureSessionAndTheServiceFiltersByIntensity() {
        LocalDate today = LocalDate.now();
        TrainingPlan plan = plan(horse, TrainingPhase.BUILD, today, today.plusDays(30));
        TrainingSession heavy = session(plan, today.plusDays(2), null, 1600, SessionIntensity.HEAVY, SessionStatus.PLANNED);
        TrainingSession medium = session(plan, today.plusDays(3), null, 1600, SessionIntensity.MEDIUM, SessionStatus.PLANNED);
        TrainingSession light = session(plan, today.plusDays(4), null, 1600, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        session(plan, today.plusDays(5), null, 1600, SessionIntensity.HEAVY, SessionStatus.CANCELED);

        // The query no longer filters by intensity: the service decides (Light is canceled only for injured or quarantined horses).
        assertThat(sessions.findFutureDemanding(horse.getId(), today)).extracting(TrainingSession::getId)
                .containsExactlyInAnyOrder(heavy.getId(), medium.getId(), light.getId());
    }

    @Test
    void plannedUpToIncludesOlderOpenDaysForTheMissedMarker() {
        LocalDate today = LocalDate.now();
        TrainingPlan plan = plan(horse, TrainingPhase.BASE, today.minusDays(10), today.plusDays(10));
        TrainingSession old = session(plan, today.minusDays(3), null, 1200, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        session(plan, today.plusDays(1), null, 1200, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        session(plan, today.minusDays(2), null, 1200, SessionIntensity.LIGHT, SessionStatus.DONE);

        assertThat(sessions.findPlannedUpTo(today)).extracting(TrainingSession::getId).containsExactly(old.getId());
    }

    @Test
    void lastThreeRatedSessionsAreNewestFirst() {
        LocalDate today = LocalDate.now();
        TrainingPlan plan = plan(horse, TrainingPhase.BASE, today.minusDays(10), today.plusDays(10));
        for (int i = 0; i < 4; i++) {
            TrainingSession s = session(plan, today.minusDays(4 - i), null, 1200, SessionIntensity.LIGHT, SessionStatus.DONE);
            s.setRating(i + 1);
            s.setEvaluatedAt(LocalDateTime.now().minusHours(10 - i));
            sessions.save(s);
        }
        session(plan, today, null, 1200, SessionIntensity.LIGHT, SessionStatus.DONE); // chưa đánh giá

        assertThat(sessions.findTop3ByPlan_Horse_IdAndRatingIsNotNullOrderByEvaluatedAtDescIdDesc(horse.getId()))
                .extracting(TrainingSession::getRating).containsExactly(4, 3, 2);
    }

    // ---- query của cảnh báo và khoá ----------------------------------------------------------------

    @Test
    void alertsListOpenFirstThenNewest() {
        ThresholdAlert handled = alert(horse, AlertMetric.HEART_RATE, "230", "220");
        handled.setHandledBy(trainer);
        handled.setHandledAt(LocalDateTime.now());
        alerts.save(handled);
        ThresholdAlert open1 = alert(horse, AlertMetric.TEMPERATURE, "39.0", "38.5");
        ThresholdAlert open2 = alert(horse, AlertMetric.HEART_RATE, "240", "220");

        List<ThresholdAlert> page = alerts.search(horse.getId(), null, null, PageRequest.of(0, 10)).getContent();
        assertThat(page).extracting(ThresholdAlert::getId).containsExactly(open2.getId(), open1.getId(), handled.getId());
        assertThat(alerts.search(horse.getId(), false, null, PageRequest.of(0, 10)).getTotalElements()).isEqualTo(2);
        assertThat(alerts.search(horse.getId(), true, null, PageRequest.of(0, 10)).getTotalElements()).isEqualTo(1);
        assertThat(alerts.countByHorse_IdAndHandledAtIsNull(horse.getId())).isEqualTo(2);
    }

    @Test
    void alertsAreCountedBySinceTimeOfTheVitalSign() {
        alert(horse, AlertMetric.HEART_RATE, "230", "220");
        assertThat(alerts.countSince(horse.getId(), LocalDateTime.now().minusDays(7))).isEqualTo(1);
        assertThat(alerts.countSince(horse.getId(), LocalDateTime.now().plusMinutes(1))).isZero();
    }

    @Test
    void openAndLiftedLocksAreTold() {
        MedicalRecord record = record(horse);
        TrainingLock lock = locks.save(TrainingLock.builder().horse(horse).record(record).placedBy(vet)
                .placedAt(LocalDateTime.now().minusDays(3)).reason("Đau gân").build());
        assertThat(locks.existsByHorse_IdAndLiftedAtIsNull(horse.getId())).isTrue();
        assertThat(locks.findFirstByHorse_IdAndLiftedAtIsNotNullOrderByLiftedAtDescIdDesc(horse.getId())).isEmpty();

        lock.setLiftedBy(vet);
        lock.setLiftedAt(LocalDateTime.now().minusDays(1));
        locks.save(lock);
        assertThat(locks.existsByHorse_IdAndLiftedAtIsNull(horse.getId())).isFalse();
        assertThat(locks.findFirstByHorse_IdAndLiftedAtIsNotNullOrderByLiftedAtDescIdDesc(horse.getId())).isPresent();
    }

    // ---- cân nặng ----------------------------------------------------------------------------------

    @Test
    void weighedVitalSignsOfAHorseAreNewestFirstAndSkipOtherHorsesAndMissingWeights() {
        TrainingPlan plan = plan(horse, TrainingPhase.BASE, LocalDate.now().minusDays(1), LocalDate.now().plusDays(20));
        TrainingSession s = session(plan, LocalDate.now(), null, 1600, SessionIntensity.LIGHT, SessionStatus.DONE);
        VitalSign first = vitalSigns.save(VitalSign.builder().session(s).recordedBy(vet).heartRateBpm(150)
                .temperatureC(new BigDecimal("37.8")).weightKg(new BigDecimal("450.0")).build());
        vitalSigns.save(VitalSign.builder().session(s).recordedBy(vet).heartRateBpm(151)
                .temperatureC(new BigDecimal("37.8")).build());
        VitalSign last = vitalSigns.save(VitalSign.builder().session(s).recordedBy(vet).heartRateBpm(152)
                .temperatureC(new BigDecimal("37.8")).weightKg(new BigDecimal("448.0")).build());

        Horse other = horse("HF2002", "Lốc Xoáy", 5, HealthStatus.ELIGIBLE);
        TrainingPlan otherPlan = plan(other, TrainingPhase.BASE, LocalDate.now().minusDays(1), LocalDate.now().plusDays(20));
        TrainingSession otherSession = session(otherPlan, LocalDate.now(), null, 1600, SessionIntensity.LIGHT, SessionStatus.DONE);
        vitalSigns.save(VitalSign.builder().session(otherSession).recordedBy(vet).heartRateBpm(150)
                .temperatureC(new BigDecimal("37.8")).weightKg(new BigDecimal("500.0")).build());

        assertThat(vitalSigns.findWeighedByHorse(horse.getId(), PageRequest.of(0, 5)))
                .extracting(VitalSign::getId).containsExactly(last.getId(), first.getId());
        assertThat(vitalSigns.findWeighedByHorse(horse.getId(), PageRequest.of(0, 1))).hasSize(1);
    }

    // ---- thông báo ---------------------------------------------------------------------------------

    @Test
    void notificationLookupSeesOnlyRecentMessagesWithSameTitle() {
        notifications.save(Notification.builder().user(trainer).title("Ngựa chưa có giáo án").content("x")
                .createdAt(LocalDateTime.now()).build());
        LocalDateTime startOfDay = LocalDate.now().atStartOfDay();

        assertThat(notifications.existsByUser_IdAndTitleAndCreatedAtAfter(trainer.getId(), "Ngựa chưa có giáo án", startOfDay)).isTrue();
        assertThat(notifications.existsByUser_IdAndTitleAndCreatedAtAfter(trainer.getId(), "Tiêu đề khác", startOfDay)).isFalse();
        assertThat(notifications.existsByUser_IdAndTitleAndCreatedAtAfter(vet.getId(), "Ngựa chưa có giáo án", startOfDay)).isFalse();
        assertThat(notifications.existsByUser_IdAndTitleAndCreatedAtAfter(trainer.getId(), "Ngựa chưa có giáo án",
                LocalDateTime.now().plusMinutes(1))).isFalse();
    }

    // ------------------------------------------------------------------------------------------------

    private ThresholdAlert alert(Horse h, AlertMetric metric, String value, String threshold) {
        TrainingPlan plan = plan(h, TrainingPhase.BASE, LocalDate.now().minusDays(1), LocalDate.now().plusDays(20));
        TrainingSession s = session(plan, LocalDate.now(), null, 1600, SessionIntensity.HEAVY, SessionStatus.DONE);
        VitalSign v = vitalSigns.save(VitalSign.builder().session(s).recordedBy(vet).heartRateBpm(230)
                .temperatureC(new BigDecimal("38.0")).build());
        return alerts.save(ThresholdAlert.builder().vitalSign(v).horse(h).metric(metric)
                .value(new BigDecimal(value)).threshold(new BigDecimal(threshold)).build());
    }
}
