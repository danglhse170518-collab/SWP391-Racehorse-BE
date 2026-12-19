package com.rtms.service;

import com.rtms.dto.request.CreateTrainingPlanRequest;
import com.rtms.dto.response.TrainingPlanResponse;
import com.rtms.dto.response.UncoveredHorseResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.MedicalRecord;
import com.rtms.entity.TrainingLock;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Flow 02 – giáo án: lập từ giáo án mẫu, các cổng sức khoẻ/khoá/Hồi phục, xem và đóng giáo án. */
class TrainingPlanFlowTest extends TrainingTestBase {

    @Autowired TrainingPlanService planService;
    @Autowired EntityManager em;

    private final LocalDate today = TODAY;

    private CreateTrainingPlanRequest request(TrainingPhase phase) {
        return new CreateTrainingPlanRequest(horse.getId(), template(phase).getId(), today, today.plusDays(28), "Tăng sức bền");
    }

    private void assertRejected(Runnable call, HttpStatus status, String message) {
        assertThatThrownBy(call::run).satisfies(e -> assertThat(statusOf(e)).isEqualTo(status))
                .hasMessageContaining(message);
    }

    // ---- giáo án mẫu ---------------------------------------------------------------------------------

    @Test
    void trainerListsTheNineActiveTemplatesOfBothPackages() {
        assertThat(planService.listTemplates()).hasSize(9);
        assertThat(planService.listTemplates(null, ServicePackage.BASIC)).hasSize(4)
                .allMatch(t -> t.servicePackage() == ServicePackage.BASIC && t.heavyPct() == 0);
        assertThat(planService.listTemplates(null, ServicePackage.ADVANCED)).hasSize(5);
    }

    // ---- áp mẫu theo gói của ngựa (GA03) ---------------------------------------------------------------

    private CreateTrainingPlanRequest requestWith(com.rtms.entity.TrainingPlanTemplate t) {
        return new CreateTrainingPlanRequest(horse.getId(), t.getId(), today, today.plusDays(28), null);
    }

    @Test
    void basicHorseUsesBasicTemplateButNotAdvanced() {
        horse.setServicePackage(ServicePackage.BASIC);
        assertThat(planService.create(requestWith(basicTemplate("Nền tảng")), auth(trainer)).status())
                .isEqualTo(PlanStatus.ACTIVE);
        assertThatThrownBy(() -> planService.create(requestWith(template(TrainingPhase.BASE)), auth(trainer)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST))
                .hasMessageContaining("không áp dụng cho ngựa Gói cơ bản");
    }

    @Test
    void advancedHorseUsesBothPackagesTemplates() {
        horse.setServicePackage(ServicePackage.ADVANCED);
        assertThat(planService.create(requestWith(basicTemplate("Nền tảng")), auth(trainer)).status())
                .isEqualTo(PlanStatus.ACTIVE);
        var next = new CreateTrainingPlanRequest(horse.getId(), template(TrainingPhase.BUILD).getId(),
                today.plusDays(29), today.plusDays(57), null);
        assertThat(planService.create(next, auth(trainer)).status()).isEqualTo(PlanStatus.ACTIVE);
    }

    @Test
    void horseWithNoPackageIsTreatedAsAdvanced() {
        horse.setServicePackage(null);
        assertThat(planService.create(requestWith(template(TrainingPhase.BUILD)), auth(trainer)).status())
                .isEqualTo(PlanStatus.ACTIVE);
    }

    @Test
    void templateWithoutPackageIsRefusedWith409() {
        var legacy = template(TrainingPhase.BASE);
        legacy.setServicePackage(null);
        templates.saveAndFlush(legacy);
        assertThatThrownBy(() -> planService.create(requestWith(legacy), auth(trainer)))
                .satisfies(e -> {
                    assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(((com.rtms.exception.ApiException) e).getCode()).isEqualTo("TEMPLATE_PACKAGE_REQUIRED");
                });
    }

    @Test
    void overridesBeyondThePackageLimitsAreRefused() {
        horse.setServicePackage(ServicePackage.BASIC);
        var base = basicTemplate("Nền tảng");
        assertThatThrownBy(() -> planService.create(new CreateTrainingPlanRequest(horse.getId(), base.getId(), today,
                today.plusDays(28), null, null, null, null, null, null, 50, 30, 20), auth(trainer)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST))
                .hasMessageContaining("Nhẹ hoặc Vừa");
        assertThatThrownBy(() -> planService.create(new CreateTrainingPlanRequest(horse.getId(), base.getId(), today,
                today.plusDays(28), null, null, null, 4, null, null, null, null, null), auth(trainer)))
                .hasMessageContaining("tối đa 3 buổi");
        assertThatThrownBy(() -> planService.create(new CreateTrainingPlanRequest(horse.getId(), base.getId(), today,
                today.plusDays(28), null, null, null, null, 100, 6000, null, null, null), auth(trainer)))
                .hasMessageContaining("200 đến 5000");
    }

    // ---- tạo giáo án ---------------------------------------------------------------------------------

    @Test
    void responsibleTrainerCreatesAPlanFromATemplate() {
        TrainingPlanResponse r = planService.create(request(TrainingPhase.BASE), auth(trainer));

        assertThat(r.status()).isEqualTo(PlanStatus.ACTIVE);
        assertThat(r.phase()).isNull(); // mẫu mới không có giai đoạn
        assertThat(r.phaseName()).isNull();
        assertThat(r.templateName()).isEqualTo("Nền tảng - Nâng cao");
        assertThat(r.horseId()).isEqualTo(horse.getId());
        assertThat(r.trainerId()).isEqualTo(trainer.getId());
        assertThat(r.goal()).isEqualTo("Tăng sức bền");
        assertThat(r.notes()).isEmpty();
        assertThat(plans.findById(r.id())).isPresent();
    }

    @Test
    void planNotesShowTheCurrentWeightWithoutBlocking() {
        horse.setWeightKg(new java.math.BigDecimal("447.5"));
        horse.setAdmittedAt(today.minusDays(30));
        horses.save(horse);

        TrainingPlanResponse r = planService.create(request(TrainingPhase.BASE), auth(trainer));

        assertThat(r.status()).isEqualTo(PlanStatus.ACTIVE);
        assertThat(r.notes()).anyMatch(n -> n.contains("447.5 kg") && n.contains(TrainingAccess.date(today.minusDays(30))));
    }

    @Test
    void planNotesHaveNoWeightLineWhenTheHorseHasNoWeight() {
        TrainingPlanResponse r = planService.create(request(TrainingPhase.BASE), auth(trainer));

        assertThat(r.status()).isEqualTo(PlanStatus.ACTIVE);
        assertThat(r.notes()).noneMatch(n -> n.contains("Cân nặng"));
    }

    @Test
    void endDateBeforeStartDateIsRejected() {
        var bad = new CreateTrainingPlanRequest(horse.getId(), template(TrainingPhase.BASE).getId(), today, today.minusDays(1), null);
        assertRejected(() -> planService.create(bad, auth(trainer)), HttpStatus.BAD_REQUEST, "Ngày kết thúc");
    }

    @Test
    void sevenDayPlanIsAllowed() {
        var seven = new CreateTrainingPlanRequest(horse.getId(), template(TrainingPhase.BASE).getId(), today, today.plusDays(6), null);
        assertThat(planService.create(seven, auth(trainer)).status()).isEqualTo(PlanStatus.ACTIVE);
    }

    @Test
    void planShorterThanSevenDaysIsRejected() {
        var six = new CreateTrainingPlanRequest(horse.getId(), template(TrainingPhase.BASE).getId(), today, today.plusDays(5), null);
        assertRejected(() -> planService.create(six, auth(trainer)), HttpStatus.BAD_REQUEST, "tối thiểu 7 ngày");
        var oneDay = new CreateTrainingPlanRequest(horse.getId(), template(TrainingPhase.BASE).getId(), today, today, null);
        assertRejected(() -> planService.create(oneDay, auth(trainer)), HttpStatus.BAD_REQUEST, "tối thiểu 7 ngày");
    }

    @Test
    void unknownTemplateIsNotFound() {
        var bad = new CreateTrainingPlanRequest(horse.getId(), 99999, today, today.plusDays(7), null);
        assertRejected(() -> planService.create(bad, auth(trainer)), HttpStatus.NOT_FOUND, "giáo án mẫu");
    }

    @Test
    void inactiveTemplateIsNotFound() {
        var base = template(TrainingPhase.BASE);
        var req = request(TrainingPhase.BASE);
        base.setActive(false);
        templates.saveAndFlush(base);
        assertRejected(() -> planService.create(req, auth(trainer)), HttpStatus.NOT_FOUND, "giáo án mẫu");
    }

    @Test
    void headTrainerWhoIsNotResponsibleGets403() {
        assertRejected(() -> planService.create(request(TrainingPhase.BASE), auth(otherTrainer)), HttpStatus.FORBIDDEN,
                "phụ trách ngựa này");
    }

    @Test
    void overlappingActivePlanIsAConflict() {
        planService.create(request(TrainingPhase.BASE), auth(trainer));
        var overlap = new CreateTrainingPlanRequest(horse.getId(), template(TrainingPhase.BUILD).getId(),
                today.plusDays(10), today.plusDays(40), null);
        assertRejected(() -> planService.create(overlap, auth(trainer)), HttpStatus.CONFLICT, "trùng thời gian");
    }

    @Test
    void aPlanStartingTheDayAfterTheCurrentOneEndsIsAccepted() {
        planService.create(request(TrainingPhase.BASE), auth(trainer));
        var next = new CreateTrainingPlanRequest(horse.getId(), template(TrainingPhase.BUILD).getId(),
                today.plusDays(29), today.plusDays(57), null);
        assertThat(planService.create(next, auth(trainer)).templateName()).isEqualTo("Tăng tải - Nâng cao");
    }

    // ---- sức khoẻ (BR-13) -----------------------------------------------------------------------------

    @Test
    void injuredHorseCannotGetAPlan() {
        horse.setHealthStatus(HealthStatus.INJURED);
        assertRejected(() -> planService.create(request(TrainingPhase.BASE), auth(trainer)), HttpStatus.BAD_REQUEST,
                "Chấn thương");
    }

    @Test
    void quarantinedHorseCannotGetAPlan() {
        horse.setHealthStatus(HealthStatus.QUARANTINE);
        assertRejected(() -> planService.create(request(TrainingPhase.BASE), auth(trainer)), HttpStatus.BAD_REQUEST,
                "Cách ly");
    }

    @Test
    void monitoringHorseGetsAPlanWithALightOnlyNote() {
        horse.setHealthStatus(HealthStatus.MONITORING);
        TrainingPlanResponse r = planService.create(request(TrainingPhase.BASE), auth(trainer));
        assertThat(r.notes()).singleElement().satisfies(n -> assertThat(n).contains("chỉ được xếp buổi tập Nhẹ"));
    }

    @Test
    void horseNotInTheCenterCannotGetAPlan() {
        for (LifeStatus status : new LifeStatus[]{LifeStatus.RETIRED, LifeStatus.SOLD, LifeStatus.NOT_ADMITTED}) {
            horse.setLifeStatus(status);
            assertRejected(() -> planService.create(request(TrainingPhase.BASE), auth(trainer)), HttpStatus.BAD_REQUEST,
                    "không ở trung tâm");
        }
    }

    // ---- khoá huấn luyện (BR-14, BR-61) ---------------------------------------------------------------

    @Test
    void horseWithTheLockFlagCannotGetAPlan() {
        horse.setTrainingLocked(true);
        assertRejected(() -> planService.create(request(TrainingPhase.RECOVERY), auth(trainer)), HttpStatus.BAD_REQUEST,
                "khoá huấn luyện");
    }

    @Test
    void horseWithAnOpenLockRecordCannotGetAPlan() {
        MedicalRecord record = record(horse);
        locks.save(TrainingLock.builder().horse(horse).record(record).placedBy(vet).placedAt(LocalDateTime.now().minusDays(2))
                .reason("Đau gân").build());
        assertRejected(() -> planService.create(request(TrainingPhase.RECOVERY), auth(trainer)), HttpStatus.BAD_REQUEST,
                "đang bị khoá");
    }

    @Test
    void firstPlanAfterALiftedLockMustBeRecovery() {
        liftedLockWithNoPlanSince();
        assertRejected(() -> planService.create(request(TrainingPhase.BASE), auth(trainer)), HttpStatus.BAD_REQUEST, "Hồi phục");
    }

    @Test
    void recoveryRuleFollowsTheRecoveryFlagNotThePhase() {
        liftedLockWithNoPlanSince();
        var flagged = template(TrainingPhase.BASE);
        flagged.setRecovery(true); // phase vẫn là BASE/null nhưng được đánh dấu hồi phục
        templates.saveAndFlush(flagged);
        assertThat(planService.create(requestWith(flagged), auth(trainer)).status()).isEqualTo(PlanStatus.ACTIVE);
    }

    @Test
    void recoveryPlanIsAcceptedAfterALiftedLock() {
        liftedLockWithNoPlanSince();
        assertThat(planService.create(request(TrainingPhase.RECOVERY), auth(trainer)).templateName()).isEqualTo("Hồi phục - Nâng cao");
    }

    @Test
    void afterTheRecoveryPlanWasMadeTheNextPlanIsFree() {
        liftedLockWithNoPlanSince();
        planService.create(request(TrainingPhase.RECOVERY), auth(trainer));
        var next = new CreateTrainingPlanRequest(horse.getId(), template(TrainingPhase.BASE).getId(),
                today.plusDays(29), today.plusDays(57), null);
        assertThat(planService.create(next, auth(trainer)).templateName()).isEqualTo("Nền tảng - Nâng cao");
    }

    @Test
    void afterALiftedLockABasicHorseNeedsTheBasicRecoveryTemplate() {
        horse.setServicePackage(ServicePackage.BASIC);
        liftedLockWithNoPlanSince();
        assertRejected(() -> planService.create(requestWith(basicTemplate("Nền tảng")), auth(trainer)), HttpStatus.BAD_REQUEST, "Hồi phục");
        assertRejected(() -> planService.create(request(TrainingPhase.RECOVERY), auth(trainer)), HttpStatus.BAD_REQUEST,
                "không áp dụng cho ngựa Gói cơ bản");
        var recovery = planService.create(requestWith(basicTemplate("Hồi phục")), auth(trainer));
        assertThat(recovery.templateName()).isEqualTo("Hồi phục - Cơ bản");
        assertThat(recovery.status()).isEqualTo(PlanStatus.ACTIVE);
    }

    @Test
    void closingTheRecoveryPlanEarlyDoesNotReimposeTheRecoveryRule() {
        liftedLockWithNoPlanSince();
        var recovery = planService.create(request(TrainingPhase.RECOVERY), auth(trainer));
        planService.close(recovery.id(), auth(trainer));
        var next = new CreateTrainingPlanRequest(horse.getId(), template(TrainingPhase.BASE).getId(),
                today.plusDays(29), today.plusDays(57), null);
        assertThat(planService.create(next, auth(trainer)).templateName()).isEqualTo("Nền tảng - Nâng cao");
    }

    @Test
    void anOlderLockedHorseThatTrainedAfterTheLiftNeedsNoRecovery() {
        MedicalRecord record = record(horse);
        locks.save(TrainingLock.builder().horse(horse).record(record).placedBy(vet).placedAt(LocalDateTime.now().minusDays(20))
                .reason("Đau gân").liftedBy(vet).liftedAt(LocalDateTime.now().minusDays(10)).build());
        plan(horse, TrainingPhase.RECOVERY, today.minusDays(9), today.minusDays(1)); // tạo bây giờ, sau lần gỡ khoá
        assertThat(planService.create(request(TrainingPhase.BASE), auth(trainer)).templateName()).isEqualTo("Nền tảng - Nâng cao");
    }

    // ---- tuổi ngựa so với giáo án mẫu ----------------------------------------------------------------

    @Test
    void horseYoungerThanTheTemplateMinimumAgeIsRejected() {
        Horse young = horse("HF2010", "Non Tơ", 2, HealthStatus.ELIGIBLE);
        var peak = new CreateTrainingPlanRequest(young.getId(), template(TrainingPhase.PEAK).getId(), today, today.plusDays(14), null);
        assertRejected(() -> planService.create(peak, auth(trainer)), HttpStatus.BAD_REQUEST, "chưa đủ 3 tuổi");
    }

    @Test
    void recoveryHasNoMinimumAgeSoYoungHorsesCanRecover() {
        Horse young = horse("HF2011", "Non Tơ Hai", 1, HealthStatus.ELIGIBLE);
        var recovery = new CreateTrainingPlanRequest(young.getId(), template(TrainingPhase.RECOVERY).getId(), today, today.plusDays(14), null);
        assertThat(planService.create(recovery, auth(trainer)).templateName()).isEqualTo("Hồi phục - Nâng cao");
    }

    // ---- xem và lọc ---------------------------------------------------------------------------------

    @Test
    void trainerManagerAndVetListPlansWithFilters() {
        Horse other = horse("HF2012", "Gió Núi", 5, HealthStatus.ELIGIBLE);
        planService.create(request(TrainingPhase.BASE), auth(trainer));
        Long otherPlan = planService.create(new CreateTrainingPlanRequest(other.getId(), template(TrainingPhase.PEAK).getId(),
                today, today.plusDays(14), null), auth(trainer)).id();
        // bộ lọc giai đoạn chỉ còn có nghĩa với giáo án cũ: gán giai đoạn cũ cho giáo án này
        var legacy = plans.findById(otherPlan).orElseThrow();
        legacy.setPhase(TrainingPhase.PEAK);
        plans.saveAndFlush(legacy);

        assertThat(planService.list(null, null, null, null, 0, 20, auth(manager)).totalItems()).isEqualTo(2);
        assertThat(planService.list(horse.getId(), null, null, null, 0, 20, auth(vet)).items()).singleElement()
                .satisfies(p -> assertThat(p.horseId()).isEqualTo(horse.getId()));
        assertThat(planService.list(null, null, TrainingPhase.PEAK, PlanStatus.ACTIVE, 0, 20, auth(trainer)).items())
                .singleElement().satisfies(p -> assertThat(p.horseId()).isEqualTo(other.getId()));
        assertThat(planService.list(null, trainer.getId(), null, null, 0, 1, auth(manager)).items()).hasSize(1);
    }

    @Test
    void listIsPaginated() {
        for (int i = 0; i < 3; i++) {
            Horse h = horse("HF21" + i, "Ngựa " + i, 4, HealthStatus.ELIGIBLE);
            planService.create(new CreateTrainingPlanRequest(h.getId(), template(TrainingPhase.BASE).getId(), today,
                    today.plusDays(7), null), auth(trainer));
        }
        var page = planService.list(null, null, null, null, 0, 2, auth(manager));
        assertThat(page.items()).hasSize(2);
        assertThat(page.totalItems()).isEqualTo(3);
        assertThat(page.totalPages()).isEqualTo(2);
    }

    @Test
    void ownerSeesThePlansOfOwnHorseOnly() {
        planService.create(request(TrainingPhase.BASE), auth(trainer));
        assertThat(planService.list(horse.getId(), null, null, null, 0, 20, auth(owner)).items()).hasSize(1);

        var stranger = user("owner2@flow2.test", RoleCode.HORSE_OWNER);
        assertRejected(() -> planService.list(horse.getId(), null, null, null, 0, 20, auth(stranger)), HttpStatus.FORBIDDEN,
                "ngựa của mình");
        assertRejected(() -> planService.list(null, null, null, null, 0, 20, auth(owner)), HttpStatus.BAD_REQUEST, "chọn ngựa");
    }

    @Test
    void detailShowsTheSessionsInOrder() {
        TrainingPlanResponse created = planService.create(request(TrainingPhase.BASE), auth(trainer));
        TrainingPlan plan = plans.findById(created.id()).orElseThrow();
        session(plan, today.plusDays(2), null, 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        session(plan, today.plusDays(1), null, 1200, SessionIntensity.LIGHT, SessionStatus.PLANNED);

        TrainingPlanResponse detail = planService.get(created.id(), auth(trainer));
        assertThat(detail.sessions()).extracting(s -> s.distanceM()).containsExactly(1200, 1000);
    }

    @Test
    void unknownPlanIsNotFound() {
        assertRejected(() -> planService.get(99999L, auth(trainer)), HttpStatus.NOT_FOUND, "giáo án");
    }

    // ---- đóng giáo án --------------------------------------------------------------------------------

    @Test
    void closingAPlanCancelsItsFuturePlannedSessions() {
        TrainingPlanResponse created = planService.create(request(TrainingPhase.BASE), auth(trainer));
        TrainingPlan plan = plans.findById(created.id()).orElseThrow();
        TrainingSession todays = session(plan, today, null, 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        TrainingSession future = session(plan, today.plusDays(3), null, 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        TrainingSession done = session(plan, today.minusDays(1), null, 1000, SessionIntensity.LIGHT, SessionStatus.DONE);

        TrainingPlanResponse closed = planService.close(created.id(), auth(trainer));

        assertThat(closed.status()).isEqualTo(PlanStatus.CLOSED);
        assertThat(closed.closedAt()).isNotNull();
        assertThat(sessions.findById(future.getId()).orElseThrow().getStatus()).isEqualTo(SessionStatus.CANCELED);
        assertThat(sessions.findById(future.getId()).orElseThrow().getCancelReason()).contains("đã đóng");
        assertThat(sessions.findById(todays.getId()).orElseThrow().getStatus()).isEqualTo(SessionStatus.PLANNED);
        assertThat(sessions.findById(done.getId()).orElseThrow().getStatus()).isEqualTo(SessionStatus.DONE);
    }

    @Test
    void managerCanClosePlansButAnotherTrainerCannot() {
        TrainingPlanResponse created = planService.create(request(TrainingPhase.BASE), auth(trainer));
        assertRejected(() -> planService.close(created.id(), auth(otherTrainer)), HttpStatus.FORBIDDEN, "phụ trách");
        assertThat(planService.close(created.id(), auth(manager)).status()).isEqualTo(PlanStatus.CLOSED);
    }

    @Test
    void closingTwiceIsRejected() {
        TrainingPlanResponse created = planService.create(request(TrainingPhase.BASE), auth(trainer));
        planService.close(created.id(), auth(trainer));
        assertRejected(() -> planService.close(created.id(), auth(trainer)), HttpStatus.BAD_REQUEST, "đã đóng");
    }

    @Test
    void aClosedPlanNoLongerBlocksANewOneOnTheSameDates() {
        TrainingPlanResponse created = planService.create(request(TrainingPhase.BASE), auth(trainer));
        planService.close(created.id(), auth(trainer));
        assertThat(planService.create(request(TrainingPhase.BUILD), auth(trainer)).templateName()).isEqualTo("Tăng tải - Nâng cao");
    }

    // ---- ngựa chưa có giáo án ------------------------------------------------------------------------

    @Test
    void horsesWithoutAnActivePlanAreListedAndCoveredOnesAreNot() {
        Horse other = horse("HF2020", "Mây Đen", 4, HealthStatus.ELIGIBLE);
        planService.create(request(TrainingPhase.BASE), auth(trainer));

        assertThat(planService.uncoveredHorses(auth(manager))).extracting(UncoveredHorseResponse::horseId)
                .contains(other.getId()).doesNotContain(horse.getId());
    }

    @Test
    void sickMonitoredOrLockedHorsesAreNotReportedAsUncovered() {
        Horse injured = horse("HF2021", "Què Chân", 4, HealthStatus.INJURED);
        Horse monitoring = horse("HF2022", "Theo Dõi", 4, HealthStatus.MONITORING);
        Horse locked = horse("HF2023", "Bị Khoá", 4, HealthStatus.ELIGIBLE);
        locked.setTrainingLocked(true);
        Horse openLock = horse("HF2024", "Khoá Bản Ghi", 4, HealthStatus.ELIGIBLE);
        locks.save(TrainingLock.builder().horse(openLock).record(record(openLock)).placedBy(vet).placedAt(LocalDateTime.now())
                .reason("Sốt").build());

        assertThat(planService.uncoveredHorses(auth(manager))).extracting(UncoveredHorseResponse::horseId)
                .doesNotContain(injured.getId(), monitoring.getId(), locked.getId(), openLock.getId());
    }

    // ---- thanh toán gói tháng đầu ----------------------------------------------------------------------

    private void assertPaymentRequired(Runnable call) {
        assertThatThrownBy(call::run).satisfies(e -> {
            assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT);
            assertThat(((com.rtms.exception.ApiException) e).getCode()).isEqualTo("INITIAL_PACKAGE_PAYMENT_REQUIRED");
        });
    }

    @Test
    void horseResponseReportsInitialPackagePaid() {
        horse.setPackageDueDate(today.plusDays(3));
        assertThat(com.rtms.dto.response.HorseResponse.from(horse).initialPackagePaid()).isFalse();
        horse.setPackageDueDate(null);
        assertThat(com.rtms.dto.response.HorseResponse.from(horse).initialPackagePaid()).isTrue();
    }

    @Test
    void unpaidHorseCannotGetAPlan() {
        horse.setPackageDueDate(today.plusDays(3));
        horses.saveAndFlush(horse);
        assertPaymentRequired(() -> planService.create(request(TrainingPhase.BASE), auth(trainer)));
        assertThat(plans.findByHorse_IdIn(java.util.List.of(horse.getId()))).isEmpty();
    }

    @Test
    void unpaidAndInjuredHorseReportsPaymentFirst() {
        horse.setPackageDueDate(today.plusDays(3));
        horse.setHealthStatus(HealthStatus.INJURED);
        assertPaymentRequired(() -> planService.create(request(TrainingPhase.BASE), auth(trainer)));
    }

    @Test
    void horseWithoutDueDateAndHorseJustPaidCanGetAPlan() {
        horse.setPackageDueDate(null);
        assertThat(planService.create(request(TrainingPhase.BASE), auth(trainer)).status()).isEqualTo(PlanStatus.ACTIVE);

        Horse other = horse("HF2030", "Vừa Trả", 4, HealthStatus.ELIGIBLE);
        other.setPackageDueDate(today.plusDays(2));
        assertPaymentRequired(() -> planService.create(new CreateTrainingPlanRequest(other.getId(),
                template(TrainingPhase.BASE).getId(), today, today.plusDays(28), null), auth(trainer)));
        other.setPackageDueDate(null); // PackagePaymentService.markPaid xoá hạn thanh toán
        assertThat(planService.create(new CreateTrainingPlanRequest(other.getId(), template(TrainingPhase.BASE).getId(),
                today, today.plusDays(28), null), auth(trainer)).status()).isEqualTo(PlanStatus.ACTIVE);
    }

    @Test
    void unpaidHorsesAreNotReportedAsUncovered() {
        Horse unpaid = horse("HF2031", "Chưa Trả", 4, HealthStatus.ELIGIBLE);
        unpaid.setPackageDueDate(today.plusDays(5));
        Horse paid = horse("HF2032", "Đã Trả", 4, HealthStatus.ELIGIBLE);

        assertThat(planService.uncoveredHorses(auth(manager))).extracting(UncoveredHorseResponse::horseId)
                .contains(paid.getId()).doesNotContain(unpaid.getId());
    }

    @Test
    void uncoveredListShowsLastPlanEndAndTrainerSeesOnlyOwnHorses() {
        TrainingPlan old = plan(horse, TrainingPhase.BASE, today.minusDays(20), today.minusDays(5));
        Horse foreign = horse("HF2025", "Của Người Khác", 4, HealthStatus.ELIGIBLE);
        foreign.setTrainer(otherTrainer);

        var mine = planService.uncoveredHorses(auth(trainer));
        assertThat(mine).extracting(UncoveredHorseResponse::horseId).contains(horse.getId()).doesNotContain(foreign.getId());
        assertThat(mine.stream().filter(h -> h.horseId().equals(horse.getId())).findFirst().orElseThrow().lastPlanEnd())
                .isEqualTo(old.getEndDate());
    }

    @Test
    void closedPlanEndsCoverageAtTheClosingDay() {
        TrainingPlanResponse created = planService.create(request(TrainingPhase.BASE), auth(trainer));
        planService.close(created.id(), auth(trainer));

        var gap = planService.horsesWithoutPlan(today).stream().filter(g -> g.horse().getId().equals(horse.getId())).findFirst();
        assertThat(gap).isPresent();
        assertThat(gap.get().lastCovered()).isEqualTo(today);
    }

    // ------------------------------------------------------------------------------------------------

    /** Khoá đã gỡ cách đây 1 ngày; giáo án cũ của ngựa được tạo từ 10 ngày trước nên chưa có giáo án nào sau lần gỡ. */
    private void liftedLockWithNoPlanSince() {
        TrainingPlan before = plan(horse, TrainingPhase.BUILD, today.minusDays(60), today.minusDays(30));
        before.setStatus(PlanStatus.CLOSED);
        plans.saveAndFlush(before);
        em.createNativeQuery("update training_plans set created_at = :t where id = :id")
                .setParameter("t", LocalDateTime.now().minusDays(10)).setParameter("id", before.getId()).executeUpdate();
        em.clear();
        locks.save(TrainingLock.builder().horse(horse).record(record(horse)).placedBy(vet)
                .placedAt(LocalDateTime.now().minusDays(5)).reason("Đau gân").liftedBy(vet)
                .liftedAt(LocalDateTime.now().minusDays(1)).build());
        horse = horses.findById(horse.getId()).orElseThrow();
    }

    // ---- flow2-backend-fixes: ngày bắt đầu không trong quá khứ (F2-08) -----------------------------------------

    @Test
    void planStartingYesterdayIsRejectedAndNothingIsCreated() {
        long before = plans.count();
        var past = new CreateTrainingPlanRequest(horse.getId(), template(TrainingPhase.BASE).getId(), today.minusDays(1),
                today.plusDays(10), null);
        assertRejected(() -> planService.create(past, auth(trainer)), HttpStatus.BAD_REQUEST, "");
        assertThat(plans.count()).isEqualTo(before);
    }

    @Test
    void planStartingTodayIsActive() {
        var now = new CreateTrainingPlanRequest(horse.getId(), template(TrainingPhase.BASE).getId(), today, today.plusDays(6), null);
        assertThat(planService.create(now, auth(trainer)).status()).isEqualTo(PlanStatus.ACTIVE);
    }

    @Test
    void futureNonOverlappingPlanIsAcceptedAndAnOverlappingOneIs409() {
        planService.create(request(TrainingPhase.BASE), auth(trainer)); // today .. today+28
        var later = new CreateTrainingPlanRequest(horse.getId(), template(TrainingPhase.BUILD).getId(), today.plusDays(40),
                today.plusDays(60), null);
        assertThat(planService.create(later, auth(trainer)).status()).isEqualTo(PlanStatus.ACTIVE);
        var overlap = new CreateTrainingPlanRequest(horse.getId(), template(TrainingPhase.BUILD).getId(), today.plusDays(20),
                today.plusDays(45), null);
        assertRejected(() -> planService.create(overlap, auth(trainer)), HttpStatus.CONFLICT, "");
    }
}
