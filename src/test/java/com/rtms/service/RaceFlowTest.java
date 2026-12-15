package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.*;
import com.rtms.dto.response.RaceEligibilityResponse;
import com.rtms.dto.response.RaceEntryResponse;
import com.rtms.dto.response.RaceHistoryResponse;
import com.rtms.dto.response.RaceResponse;
import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Flow 05: đăng ký ngựa → chủ duyệt trong 48 giờ → huỷ / nhập kết quả → lịch sử thành tích. */
@SpringBootTest
@Transactional
class RaceFlowTest {

    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired HorseRepository horses;
    @Autowired RaceRepository races;
    @Autowired RaceEntryRepository entries;
    @Autowired CostEntryRepository costs;
    @Autowired AuditLogRepository auditLogs;
    @Autowired NotificationRepository notifications;
    @Autowired PreviousRaceRecordRepository previousRaces;
    @Autowired RaceService raceService;
    @Autowired RaceEntryService raceEntryService;
    @Autowired EmergencyTrainingLockService emergencyLocks;
    @Autowired RoutineExamService routineExams;

    User trainer, otherTrainer, owner, otherOwner, manager;
    Horse horse;
    RaceResponse race;

    @BeforeEach
    void setUp() {
        trainer = user("ht@flow5.test", RoleCode.HEAD_TRAINER);
        otherTrainer = user("ht2@flow5.test", RoleCode.HEAD_TRAINER);
        owner = user("owner@flow5.test", RoleCode.HORSE_OWNER);
        otherOwner = user("owner2@flow5.test", RoleCode.HORSE_OWNER);
        manager = user("cm@flow5.test", RoleCode.CLUB_MANAGER);
        horse = horses.save(Horse.builder().code("HF5001").name("Sao Mai").photoUrl("/uploads/h.jpg")
                .sex(HorseSex.MALE).birthDate(LocalDate.now().minusYears(4)).owner(owner).trainer(trainer)
                .healthStatus(HealthStatus.ELIGIBLE).lifeStatus(LifeStatus.ACTIVE).build());
        race = raceService.create(raceRequest(3, 6, new BigDecimal("2000000")));
    }

    private SaveRaceRequest raceRequest(Integer minAge, Integer maxAge, BigDecimal fee) {
        LocalDateTime date = LocalDateTime.now().plusDays(10).withNano(0);
        return new SaveRaceRequest("Cúp Mùa Xuân", "Hội Đua Ngựa", date, "Trường đua Phú Thọ", 1600, Surface.TURF,
                "G3", minAge, maxAge, fee, date.minusDays(3));
    }

    private User user(String email, RoleCode role) {
        return users.save(User.builder().role(roles.findByCode(role).orElseThrow()).fullName("Test " + role)
                .email(email).phone(String.format("08%08d", Math.abs(email.hashCode()) % 100_000_000))
                .passwordHash("x").emailVerified(true).build());
    }

    private AuthUser auth(User u) {
        return new AuthUser(u.getId(), u.getEmail(), u.getRole().getCode(), Set.of(), false, "t", Instant.now());
    }

    @Test
    void horseWithoutResponsibleTrainerCannotBeRegistered() {
        horse.setTrainer(null);
        assertThatThrownBy(this::register).isInstanceOf(ApiException.class)
                .hasMessageContaining("chưa được phân công HLV");
    }

    private RaceEntryResponse register() {
        return raceEntryService.register(new RegisterRaceEntryRequest(race.id(), horse.getId()), auth(trainer));
    }

    private RaceEntryResponse confirmed() {
        return raceEntryService.approve(register().id(), null, auth(owner));
    }

    /** Đưa giải về quá khứ để nhập kết quả. */
    private void raceIsOver() {
        Race r = races.findById(race.id()).orElseThrow();
        r.setRegistrationDeadline(LocalDateTime.now().minusDays(2));
        r.setRaceDate(LocalDateTime.now().minusHours(2));
        races.flush();
    }

    private List<CostEntry> entryCosts(Long entryId) {
        return costs.findBySourceTypeAndSourceId("RACE_ENTRY", entryId);
    }

    private List<String> titlesOf(User u) {
        return notifications.findByUser_IdOrderByIdDesc(u.getId(), PageRequest.of(0, 50)).stream()
                .map(Notification::getTitle).toList();
    }

    private static HttpStatus statusOf(Throwable e) {
        return ((ApiException) e).getStatus();
    }

    @Test
    void basicPackageRacesOncePerMonthAndAdvancedHasNoLimit() {
        horse.setServicePackage(ServicePackage.BASIC);
        Long first = register().id();
        SaveRaceRequest sameMonth = raceRequest(3, 6, new BigDecimal("2000000"));
        var second = raceService.create(new SaveRaceRequest("Cúp Mùa Hạ", sameMonth.organizer(), sameMonth.raceDate().plusMinutes(30),
                sameMonth.location(), sameMonth.distanceM(), sameMonth.surface(), sameMonth.raceClass(), 3, 6,
                sameMonth.entryFee(), sameMonth.registrationDeadline()));
        assertThat(raceEntryService.eligibility(second.id(), horse.getId()).reasons())
                .anySatisfy(r -> assertThat(r).contains("Gói cơ bản tối đa 1 giải mỗi tháng"));
        // Duyệt lại lượt đầu không tự đếm chính nó.
        assertThat(raceEntryService.approve(first, null, auth(owner)).status()).isEqualTo(RaceEntryStatus.CONFIRMED);

        horse.setServicePackage(ServicePackage.ADVANCED);
        assertThat(raceEntryService.eligibility(second.id(), horse.getId()).reasons())
                .noneSatisfy(r -> assertThat(r).contains("Gói cơ bản"));
    }

    @Test
    void registerCreatesWaitingEntryAndNotifiesOwner() {
        RaceEntryResponse e = register();
        assertThat(e.status()).isEqualTo(RaceEntryStatus.WAITING_OWNER);
        assertThat(e.approveBy()).isBeforeOrEqualTo(LocalDateTime.now().plusHours(48));
        assertThat(titlesOf(owner)).anyMatch(t -> t.contains("được đăng ký giải"));
    }

    @Test
    void eligibilityListsEveryReason() {
        horse.setHealthStatus(HealthStatus.INJURED);
        horse.setTrainingLocked(true);
        horse.setBirthDate(LocalDate.now().minusYears(2));
        RaceEligibilityResponse r = raceEntryService.eligibility(race.id(), horse.getId());
        assertThat(r.eligible()).isFalse();
        assertThat(r.reasons()).hasSize(3)
                .anyMatch(s -> s.contains("Chấn thương")).anyMatch(s -> s.contains("khoá tập"))
                .anyMatch(s -> s.contains("2 tuổi"));
        assertThatThrownBy(this::register).satisfies(ex -> assertThat(statusOf(ex)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void missingBirthDateAndInactiveHorseAreRejected() {
        horse.setBirthDate(null);
        horse.setLifeStatus(LifeStatus.RETIRED);
        assertThat(raceEntryService.eligibility(race.id(), horse.getId()).reasons())
                .anyMatch(s -> s.contains("ngày sinh")).anyMatch(s -> s.contains("không ở trung tâm"));
    }

    @Test
    void registrationDeadlinePassedIsRejected() {
        races.findById(race.id()).orElseThrow().setRegistrationDeadline(LocalDateTime.now().minusMinutes(1));
        assertThat(raceEntryService.eligibility(race.id(), horse.getId()).reasons())
                .anyMatch(s -> s.contains("hết hạn đăng ký"));
    }

    @Test
    void oneActiveEntryPerRaceButDeclinedCanBeRegisteredAgain() {
        RaceEntryResponse first = register();
        assertThatThrownBy(this::register).hasMessageContaining("đã có lượt đăng ký");
        raceEntryService.decline(first.id(), new OwnerDecisionRequest("Chưa muốn đua"), auth(owner));
        assertThat(titlesOf(trainer)).anyMatch(t -> t.startsWith("Chủ ngựa từ chối"));
        assertThat(register().status()).isEqualTo(RaceEntryStatus.WAITING_OWNER);
    }

    @Test
    void onlyResponsibleTrainerCanRegister() {
        assertThatThrownBy(() -> raceEntryService.register(new RegisterRaceEntryRequest(race.id(), horse.getId()),
                auth(otherTrainer))).satisfies(ex -> assertThat(statusOf(ex)).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void ownerApprovalConfirmsAndChargesEntryFeeOnce() {
        RaceEntryResponse e = register();
        assertThatThrownBy(() -> raceEntryService.approve(e.id(), null, auth(otherOwner)))
                .satisfies(ex -> assertThat(statusOf(ex)).isEqualTo(HttpStatus.FORBIDDEN));
        RaceEntryResponse ok = raceEntryService.approve(e.id(), null, auth(owner));
        assertThat(ok.status()).isEqualTo(RaceEntryStatus.CONFIRMED);
        assertThat(entryCosts(e.id())).singleElement().satisfies(c -> {
            assertThat(c.getCategory()).isEqualTo(CostCategory.ENTRY);
            assertThat(c.getAmount()).isEqualByComparingTo("2000000");
        });
        assertThatThrownBy(() -> raceEntryService.approve(e.id(), null, auth(owner)))
                .satisfies(ex -> assertThat(statusOf(ex)).isEqualTo(HttpStatus.CONFLICT));
        assertThat(titlesOf(manager)).anyMatch(t -> t.startsWith("Chủ ngựa đã duyệt"));
    }

    @Test
    void approvalRechecksHealth() {
        RaceEntryResponse e = register();
        horse.setHealthStatus(HealthStatus.QUARANTINE);
        assertThatThrownBy(() -> raceEntryService.approve(e.id(), null, auth(owner)))
                .hasMessageContaining("không còn đủ điều kiện");
    }

    @Test
    void waitingEntryExpiresAfter48Hours() {
        RaceEntryResponse e = register();
        assertThat(raceEntryService.expireWaiting(LocalDateTime.now().plusHours(47))).isZero();
        assertThat(raceEntryService.expireWaiting(LocalDateTime.now().plusHours(49))).isEqualTo(1);
        RaceEntry saved = entries.findById(e.id()).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(RaceEntryStatus.CANCELED);
        assertThat(saved.getCancelReason()).contains("48 giờ");
        assertThat(titlesOf(trainer)).anyMatch(t -> t.startsWith("Huỷ đăng ký"));
    }

    @Test
    void cancelingConfirmedEntryRemovesUnbilledFee() {
        RaceEntryResponse e = confirmed();
        assertThatThrownBy(() -> raceEntryService.cancel(e.id(), "x", auth(otherTrainer)))
                .satisfies(ex -> assertThat(statusOf(ex)).isEqualTo(HttpStatus.FORBIDDEN));
        RaceEntryResponse c = raceEntryService.cancel(e.id(), "Ngựa mệt", auth(trainer));
        assertThat(c.status()).isEqualTo(RaceEntryStatus.CANCELED);
        assertThat(entryCosts(e.id())).isEmpty();
    }

    @Test
    void billedFeeIsKeptWhenCanceled() {
        RaceEntryResponse e = confirmed();
        entryCosts(e.id()).forEach(c -> c.setInvoiceLineId(99L));
        raceEntryService.cancel(e.id(), "Đổi kế hoạch", auth(manager));
        assertThat(entryCosts(e.id())).hasSize(1);
    }

    @Test
    void emergencyLockCancelsUnracedEntryAndRemovesOnlyUnbilledFees() {
        var vet = user("vet@flow5.test", RoleCode.VETERINARIAN);
        var entry = confirmed();
        assertThat(entryCosts(entry.id())).hasSize(1);
        emergencyLocks.place(horse.getId(), vet.getId(), "Kiểm tra sức khỏe");
        assertThat(entries.findById(entry.id()).orElseThrow().getStatus()).isEqualTo(RaceEntryStatus.CANCELED);
        assertThat(entryCosts(entry.id())).isEmpty();
        assertThat(titlesOf(owner)).anyMatch(title -> title.startsWith("Huỷ đăng ký"));
        assertThat(titlesOf(trainer)).anyMatch(title -> title.startsWith("Huỷ đăng ký"));
    }

    @Test
    void quarantineCancelsUpcomingEntryButKeepsBilledFee() {
        var vet = user("vet@flow5.test", RoleCode.VETERINARIAN);
        var entry = confirmed();
        entryCosts(entry.id()).forEach(cost -> cost.setInvoiceLineId(99L));
        routineExams.record(horse.getId(), auth(vet), new RoutineExamRequest(
                HealthStatus.QUARANTINE, BigDecimal.valueOf(480), null, null, null, null));
        assertThat(entries.findById(entry.id()).orElseThrow().getStatus()).isEqualTo(RaceEntryStatus.CANCELED);
        assertThat(entryCosts(entry.id())).hasSize(1);
    }

    @Test
    void injuryDoesNotCancelPastRace() {
        var vet = user("vet@flow5.test", RoleCode.VETERINARIAN);
        var entry = confirmed();
        raceIsOver();
        routineExams.record(horse.getId(), auth(vet), new RoutineExamRequest(
                HealthStatus.INJURED, BigDecimal.valueOf(480), null, null, null, null));
        assertThat(entries.findById(entry.id()).orElseThrow().getStatus()).isEqualTo(RaceEntryStatus.CONFIRMED);
        assertThat(entryCosts(entry.id())).hasSize(1);
    }

    @Test
    void cancelForHorseCancelsUpcomingEntries() {
        RaceEntryResponse e = confirmed();
        assertThat(raceEntryService.cancelForHorse(horse, "Ngựa bị khoá tập")).isEqualTo(1);
        assertThat(entries.findById(e.id()).orElseThrow().getStatus()).isEqualTo(RaceEntryStatus.CANCELED);
    }

    @Test
    void resultOnlyAfterRaceWithUniquePositionAndAuditedEdits() {
        RaceEntryResponse e = confirmed();
        RaceResultRequest win = new RaceResultRequest(1, "1:36.20", new BigDecimal("50000000"), false);
        assertThatThrownBy(() -> raceEntryService.enterResult(e.id(), win, auth(manager)))
                .hasMessageContaining("chưa diễn ra");

        Horse second = horses.save(Horse.builder().code("HF5002").name("Bão Lửa").photoUrl("/uploads/h.jpg")
                .sex(HorseSex.FEMALE).birthDate(LocalDate.now().minusYears(5)).owner(owner).trainer(trainer)
                .healthStatus(HealthStatus.ELIGIBLE).lifeStatus(LifeStatus.ACTIVE).build());
        Long secondId = raceEntryService.approve(raceEntryService.register(
                new RegisterRaceEntryRequest(race.id(), second.getId()), auth(trainer)).id(), null, auth(owner)).id();

        raceIsOver();
        RaceEntryResponse r = raceEntryService.enterResult(e.id(), win, auth(manager));
        assertThat(r.finishPosition()).isEqualTo(1);
        assertThat(titlesOf(owner)).anyMatch(t -> t.startsWith("Kết quả giải"));
        assertThatThrownBy(() -> raceEntryService.enterResult(secondId, win, auth(manager)))
                .hasMessageContaining("Hạng 1 đã có");
        RaceEntryResponse dnf = raceEntryService.enterResult(secondId,
                new RaceResultRequest(null, null, null, true), auth(manager));
        assertThat(dnf.notFinished()).isTrue();
        assertThat(dnf.finishPosition()).isNull();

        raceEntryService.enterResult(e.id(), new RaceResultRequest(2, "1:37.00", new BigDecimal("20000000"), false),
                auth(manager));
        assertThat(auditLogs.findAll()).anyMatch(a -> a.getAction().equals("RACE_RESULT_UPDATE"));
    }

    @Test
    void historyCombinesPreviousAndCenterRaces() {
        previousRaces.save(PreviousRaceRecord.builder().horse(horse).raceName("Cúp cũ")
                .raceDate(LocalDate.now().minusYears(1)).finishPosition(1).prizeAmount(new BigDecimal("10000000")).build());
        RaceEntryResponse e = confirmed();
        raceIsOver();
        raceEntryService.enterResult(e.id(), new RaceResultRequest(3, null, new BigDecimal("5000000"), false), auth(manager));
        RaceHistoryResponse h = raceEntryService.history(horse.getId(), auth(owner));
        assertThat(h.raceCount()).isEqualTo(2);
        assertThat(h.wins()).isEqualTo(1);
        assertThat(h.totalPrize()).isEqualByComparingTo("15000000");
        assertThat(h.races().get(0).source()).isEqualTo("CENTER");
        assertThatThrownBy(() -> raceEntryService.history(horse.getId(), auth(otherOwner)))
                .satisfies(ex -> assertThat(statusOf(ex)).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void raceRulesForCreateUpdateDelete() {
        SaveRaceRequest bad = raceRequest(5, 3, BigDecimal.TEN);
        assertThatThrownBy(() -> raceService.create(bad)).hasMessageContaining("Tuổi tối đa");
        LocalDateTime d = LocalDateTime.now().plusDays(5);
        assertThatThrownBy(() -> raceService.create(new SaveRaceRequest("X", null, d, "Y", 1000, Surface.DIRT, null,
                null, null, BigDecimal.ONE, d.plusHours(1)))).hasMessageContaining("Hạn đăng ký");

        confirmed();
        assertThatThrownBy(() -> raceService.update(race.id(), raceRequest(3, 6, new BigDecimal("3000000"))))
                .hasMessageContaining("không đổi lệ phí");
        assertThatThrownBy(() -> raceService.delete(race.id())).hasMessageContaining("không xoá được");
        RaceResponse other = raceService.create(raceRequest(null, null, BigDecimal.ZERO));
        raceService.delete(other.id());
        assertThat(races.findById(other.id())).isEmpty();
    }

    @Test
    void ownerSeesOnlyOwnEntries() {
        register();
        assertThat(raceEntryService.search(null, null, null, 0, 20, auth(owner)).totalItems()).isEqualTo(1);
        assertThat(raceEntryService.search(null, null, null, 0, 20, auth(otherOwner)).totalItems()).isZero();
    }
}
