package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.PapersCheckRequest;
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

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Huỷ hồ sơ (BR-53), hẹn lại khi ngựa không đến (BR-54) và hàng chờ ô chuồng (BR-56). */
@SpringBootTest
@Transactional
class AdmissionQueueTest {

    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired HorseRepository horses;
    @Autowired HorseAdmissionRepository admissions;
    @Autowired NotificationRepository notifications;
    @Autowired AdmissionService service;
    @Autowired StableAreaRepository areas;
    @Autowired StallRepository stallRepo;
    @Autowired MedicalRecordRepository records;
    @Autowired VetShiftRepository shifts;

    User owner, otherOwner, manager, vet;

    @BeforeEach
    void setUp() {
        owner = user("owner@queue.test", RoleCode.HORSE_OWNER);
        otherOwner = user("owner2@queue.test", RoleCode.HORSE_OWNER);
        manager = user("cm@queue.test", RoleCode.CLUB_MANAGER);
        vet = user("vet@queue.test", RoleCode.VETERINARIAN);
        for (LocalDate date : java.util.Set.copyOf(
                java.util.List.of(LocalDate.now(), futureWorkday(0), futureWorkday(2), futureWorkday(5)))) {
            shifts.save(new VetShift(vet, date, ShiftType.MORNING));
        }
        // Hàng chờ của test bắt đầu rỗng.
        admissions.findByStatusOrderByQueuedAtAscIdAsc(AdmissionStatus.WAITING_STALL)
                .forEach(a -> a.setStatus(AdmissionStatus.CANCELLED));
    }

    private LocalDate futureWorkday(int days) {
        return com.rtms.support.Workdays.onOrAfter(LocalDate.now().plusDays(days));
    }

    private User user(String email, RoleCode role) {
        return users.save(User.builder().role(roles.findByCode(role).orElseThrow()).fullName("Test " + email)
                .email(email).phone(String.format("079%07d", Math.abs(email.hashCode()) % 10_000_000))
                .passwordHash("x").emailVerified(true).build());
    }

    private HorseAdmission dossier(String code, AdmissionStatus status) {
        Horse h = horses.save(Horse.builder().code(code).name("Ngựa " + code).photoUrl("/h.jpg").sex(HorseSex.MALE)
                .owner(owner).lifeStatus(LifeStatus.PENDING_ADMISSION)
                .registrationStatus(HorseRegistrationStatus.SUBMITTED).build());
        HorseAdmission saved = admissions.save(HorseAdmission.builder().horse(h).status(status).submittedAt(LocalDateTime.now())
                .arrivalDate(status == AdmissionStatus.SCHEDULED ? LocalDate.now().plusDays(1) : null).build());
        if (status == AdmissionStatus.SUBMITTED) service.approveDossier(auth(manager), saved.getId());
        return saved;
    }

    private static AuthUser auth(User u) {
        return new AuthUser(u.getId(), u.getEmail(), u.getRole().getCode(), Set.of(), false, "t", Instant.now());
    }

    private static HttpStatus statusOf(Throwable e) {
        return ((ApiException) e).getStatus();
    }

    private List<String> titlesOf(User u) {
        return notifications.findByUser_IdOrderByIdDesc(u.getId(), PageRequest.of(0, 50)).stream()
                .map(Notification::getTitle).toList();
    }

    private Stall freeStall(String code) {
        StableArea area = areas.save(StableArea.builder().name("Khu " + code).build());
        return stallRepo.save(Stall.builder().area(area).code(code).build());
    }

    @Test
    void schedulingReservesAStallAndRejectionReleasesIt() {
        HorseAdmission a = dossier("HQ010", AdmissionStatus.SUBMITTED);
        Stall stall = freeStall("Q-010");
        service.scheduleArrival(auth(manager), a.getId(), futureWorkday(0), null, stall.getId(), ShiftType.MORNING, null);
        assertThat(a.getReservedStall()).isEqualTo(stall);
        assertThat(stall.getStatus()).isEqualTo(StallStatus.RESERVED);
        assertThat(titlesOf(owner)).contains("Đã giữ chỗ ô chuồng");

        service.reject(auth(manager), a.getId(), "Giấy tờ không khớp");
        assertThat(stall.getStatus()).isEqualTo(StallStatus.AVAILABLE);
        assertThat(a.getReservedStall()).isNull();
    }

    @Test
    void noFreeStallMeansTheDossierMustWait() {
        stallRepo.findAvailableForAdmission().forEach(s -> s.setStatus(StallStatus.MAINTENANCE));
        HorseAdmission a = dossier("HQ011", AdmissionStatus.SUBMITTED);
        var result = service.scheduleArrival(auth(manager), a.getId(), futureWorkday(0), null, null, ShiftType.MORNING, null);
        assertThat(result.status()).isEqualTo(AdmissionStatus.WAITING_STALL);
        assertThat(result.queue().reason()).isEqualTo("NO_STALL");
        assertThat(result.arrivalDate()).isNull();
        assertThat(result.reservedStall()).isNull();
    }

    @Test
    void notFitDecisionRejectsDossierAndReleasesStall() {
        HorseAdmission a = dossier("HQ012", AdmissionStatus.SUBMITTED);
        Stall stall = freeStall("Q-012");
        service.scheduleArrival(auth(manager), a.getId(), futureWorkday(0), null, stall.getId(), ShiftType.MORNING, null);
        a.setArrivalDate(LocalDate.now()); // ngựa đã đến, kể cả khi test chạy vào Chủ nhật
        User examiner = a.getAssignedVet();
        a.setPapersChecked(true);
        a.setExamRecord(records.save(MedicalRecord.builder().horse(a.getHorse()).vet(examiner).examDate(LocalDateTime.now())
                .diagnosis("Viêm gân cấp").build()));

        var r = service.decideExam(auth(examiner), a.getId(), false);
        assertThat(r.status()).isEqualTo(AdmissionStatus.REJECTED);
        assertThat(a.getDecisionReason()).contains("Viêm gân cấp");
        assertThat(a.getHorse().getLifeStatus()).isEqualTo(LifeStatus.NOT_ADMITTED);
        assertThat(stall.getStatus()).isEqualTo(StallStatus.AVAILABLE);
        assertThat(titlesOf(owner)).contains("Hồ sơ ngựa bị từ chối");
    }

    @Test
    void assignsVetWithFewestUnfinishedExamsAndRejectsClosedDates() {
        User second = user("second-vet@queue.test", RoleCode.VETERINARIAN);
        LocalDate day = futureWorkday(2);
        shifts.save(new VetShift(second, day, ShiftType.MORNING));
        HorseAdmission loaded = dossier("HQ013", AdmissionStatus.SCHEDULED);
        loaded.setAssignedVet(vet);
        loaded.setArrivalDate(day);
        loaded.setShiftType(ShiftType.MORNING);
        HorseAdmission next = dossier("HQ014", AdmissionStatus.SUBMITTED);
        Stall stall = freeStall("Q-014");
        LocalDate sunday = day.with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.SUNDAY));
        assertThatThrownBy(() -> service.scheduleArrival(auth(manager), next.getId(), sunday, null,
                    stall.getId(), ShiftType.MORNING, null)).hasMessageContaining("Chủ nhật");
        assertThat(service.scheduleArrival(auth(manager), next.getId(), day, null, stall.getId(), ShiftType.MORNING, null)
                    .assignedVetId()).isEqualTo(second.getId());
    }

    @Test
    void checkingOriginalsHandsOffOnlyOnceAndOnlyToAnAvailableVet() {
        HorseAdmission a = dossier("HQ018", AdmissionStatus.SCHEDULED);
        a.setArrivalDate(LocalDate.now());
        a.setAssignedVet(vet);
        a.setShiftType(ShiftType.MORNING);
        PapersCheckRequest match = new PapersCheckRequest(null, true);
        vet.setLockedUntil(LocalDateTime.now().plusHours(1));
        assertThatThrownBy(() -> service.checkPapers(auth(manager), a.getId(), match))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
        assertThat(a.isPapersChecked()).isFalse();
        assertThat(titlesOf(vet)).isEmpty();

        vet.setLockedUntil(null);
        assertThat(service.checkPapers(auth(manager), a.getId(), match).papersChecked()).isTrue();
        assertThat(service.checkPapers(auth(manager), a.getId(), match).papersChecked()).isTrue();
        assertThat(titlesOf(vet)).containsExactly("Đã duyệt giấy tờ · Chờ khám nhập chuồng");
    }

    @Test
    void managerCanChooseVetOnScheduleAndRescheduleOnlyWhenAvailableInSelectedShift() {
        User second = user("second-vet@queue.test", RoleCode.VETERINARIAN);
        LocalDate day = futureWorkday(2);
        shifts.save(new VetShift(second, day, ShiftType.AFTERNOON));
        HorseAdmission a = dossier("HQ015", AdmissionStatus.SUBMITTED);
        Stall stall = freeStall("Q-015");
        assertThat(service.scheduleArrival(auth(manager), a.getId(), day, null, stall.getId(), ShiftType.MORNING,
                vet.getId()).assignedVetId()).isEqualTo(vet.getId());
        assertThatThrownBy(() -> service.reschedule(auth(manager), a.getId(), day, ShiftType.MORNING, second.getId()))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
        second.setLockedUntil(LocalDateTime.now().plusHours(1));
        assertThatThrownBy(() -> service.reschedule(auth(manager), a.getId(), day, ShiftType.AFTERNOON, second.getId()))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
        second.setLockedUntil(null);
        assertThat(service.reschedule(auth(manager), a.getId(), day, ShiftType.AFTERNOON, second.getId()).assignedVetId())
                .isEqualTo(second.getId());
        assertThatThrownBy(() -> service.get(auth(vet), a.getId()))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.NOT_FOUND));
        assertThat(service.get(auth(second), a.getId()).shiftType()).isEqualTo(ShiftType.AFTERNOON);
        assertThat(titlesOf(vet)).isEmpty();
        assertThat(titlesOf(second)).isEmpty();
    }

    @Test
    void examinedDossierCanWaitForStaffThenResumeAdmissionWithOriginalExamAndStall() {
        HorseAdmission a = dossier("HQ016", AdmissionStatus.SCHEDULED);
        a.setArrivalDate(LocalDate.now().minusDays(1));
        Stall reserved = freeStall("Q-016");
        reserved.setStatus(StallStatus.RESERVED);
        a.setReservedStall(reserved);
        a.setPapersChecked(true);
        a.setAssignedVet(vet);
        var exam = records.save(MedicalRecord.builder().horse(a.getHorse()).vet(vet).examDate(LocalDateTime.now())
                .diagnosis("Đủ điều kiện").approvedForAdmission(true).build());
        a.setExamRecord(exam);

        var waiting = service.waitInQueue(auth(manager), a.getId(), QueueReason.NO_STAFF);
        assertThat(waiting.status()).isEqualTo(AdmissionStatus.WAITING_STALL);
        assertThat(waiting.queue().reason()).isEqualTo("NO_STAFF");
        assertThat(waiting.exam().id()).isEqualTo(exam.getId());
        assertThat(reserved.getStatus()).isEqualTo(StallStatus.RESERVED);
        assertThatThrownBy(() -> service.scheduleArrival(auth(manager), a.getId(), futureWorkday(2), null,
                null, ShiftType.MORNING, null)).satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));

        HorseAdmission next = dossier("HQ017", AdmissionStatus.SUBMITTED);
        assertThat(service.scheduleArrival(auth(manager), next.getId(), futureWorkday(2), null,
                freeStall("Q-017").getId(), ShiftType.MORNING, vet.getId()).status()).isEqualTo(AdmissionStatus.SCHEDULED);
        User trainer = user("trainer@queue.test", RoleCode.HEAD_TRAINER);
        var accepted = service.admit(auth(manager), a.getId(), null, trainer.getId(), vet.getId());
        assertThat(accepted.status()).isEqualTo(AdmissionStatus.ADMITTED);
        assertThat(notifications.findByUser_IdOrderByIdDesc(trainer.getId(), org.springframework.data.domain.PageRequest.of(0, 20)))
                .anyMatch(n -> n.getTitle().equals("Cần lập khẩu phần cho ngựa mới"));
        assertThat(accepted.exam().id()).isEqualTo(exam.getId());
        assertThat(a.getHorse().getStall()).isEqualTo(reserved);
        assertThat(reserved.getStatus()).isEqualTo(StallStatus.OCCUPIED);
    }

    @Test
    void ownerCancelsOwnReturnedDossierButCannotCancelAfterResubmission() {
        HorseAdmission a = dossier("HQ001", AdmissionStatus.RETURNED);
        assertThatThrownBy(() -> service.cancel(auth(otherOwner), a.getId(), null))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.NOT_FOUND));
        a.setStatus(AdmissionStatus.SUBMITTED);
        assertThatThrownBy(() -> service.cancel(auth(owner), a.getId(), null))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
        assertThat(a.getStatus()).isEqualTo(AdmissionStatus.SUBMITTED);
        a.setStatus(AdmissionStatus.RETURNED);

        var r = service.cancel(auth(owner), a.getId(), "Đổi ý");
        assertThat(r.status()).isEqualTo(AdmissionStatus.CANCELLED);
        assertThat(a.getCancelledAt()).isNotNull();
        assertThat(a.getHorse().getLifeStatus()).isEqualTo(LifeStatus.NOT_ADMITTED);
        assertThat(titlesOf(manager)).contains("Chủ ngựa huỷ hồ sơ");
        assertThatThrownBy(() -> service.cancel(auth(owner), a.getId(), null))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void managerReschedulesOrCancelsWhenHorseDoesNotArrive() {
        HorseAdmission a = dossier("HQ002", AdmissionStatus.SCHEDULED);
        LocalDate later = futureWorkday(5);
        assertThat(service.reschedule(auth(manager), a.getId(), later, ShiftType.MORNING, null).arrivalDate()).isEqualTo(later);
        assertThat(titlesOf(owner)).contains("Đã đổi ngày đưa ngựa đến");

        assertThatThrownBy(() -> service.cancel(auth(manager), a.getId(), " "))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        a.setPapersChecked(true);
        assertThatThrownBy(() -> service.reschedule(auth(manager), a.getId(), later, ShiftType.MORNING, null))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
        assertThat(service.cancel(auth(manager), a.getId(), "Chủ ngựa không đưa ngựa đến").status())
                .isEqualTo(AdmissionStatus.CANCELLED);
        assertThat(titlesOf(owner)).contains("Hồ sơ ngựa đã bị huỷ");
    }

    @Test
    void queueKeepsOrderAndSkippingNeedsAReason() {
        HorseAdmission first = dossier("HQ003", AdmissionStatus.SUBMITTED);
        HorseAdmission second = dossier("HQ004", AdmissionStatus.SUBMITTED);
        HorseAdmission fresh = dossier("HQ005", AdmissionStatus.SUBMITTED);

        assertThat(service.waitInQueue(auth(manager), first.getId(), QueueReason.NO_STALL).queue().position()).isEqualTo(1);
        var r = service.waitInQueue(auth(manager), second.getId(), QueueReason.NO_STAFF);
        assertThat(r.queue().position()).isEqualTo(2);
        assertThat(r.queue().reasonLabel()).isEqualTo("Thiếu nhân sự");
        assertThat(service.get(auth(owner), second.getId()).queue().position()).isEqualTo(2);
        assertThat(service.waitingQueue()).extracting(x -> x.id()).containsExactly(first.getId(), second.getId());

        LocalDate day = futureWorkday(2);
        assertThatThrownBy(() -> service.scheduleArrival(auth(manager), second.getId(), day, null, null, ShiftType.MORNING, null))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
        assertThatThrownBy(() -> service.scheduleArrival(auth(manager), fresh.getId(), day, "", null, ShiftType.MORNING, null))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));

        assertThat(service.scheduleArrival(auth(manager), first.getId(), day, null, null, ShiftType.MORNING, null).status())
                .isEqualTo(AdmissionStatus.SCHEDULED);
        assertThat(service.scheduleArrival(auth(manager), fresh.getId(), day, "Ngựa thi đấu gấp", null, ShiftType.MORNING, null).status())
                .isEqualTo(AdmissionStatus.SCHEDULED);
        assertThat(fresh.getSkipReason()).isEqualTo("Ngựa thi đấu gấp");
        assertThat(service.get(auth(owner), second.getId()).queue().position()).isEqualTo(1);
    }

    @Test
    void ownerCanOnlyViewQueueAndPreviousConfirmationDoesNotExpireDossier() {
        HorseAdmission a = dossier("HQ006", AdmissionStatus.SUBMITTED);
        service.waitInQueue(auth(manager), a.getId(), QueueReason.NO_STALL);
        LocalDateTime now = LocalDateTime.now();
        a.setQueuedAt(now.minusDays(61));
        a.setQueueCheckSentAt(now.minusDays(8));
        assertThatThrownBy(() -> service.stayInQueue(auth(owner), a.getId()))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
        assertThatThrownBy(() -> service.cancel(auth(owner), a.getId(), null))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
        assertThat(service.notifyManagerOfAvailableStall()).isTrue();
        assertThat(service.get(auth(owner), a.getId()).status()).isEqualTo(AdmissionStatus.WAITING_STALL);
        assertThat(a.getCancelledAt()).isNull();
        assertThat(a.getQueueConfirmedAt()).isNull();
        assertThat(titlesOf(owner)).doesNotContain("Bạn có muốn tiếp tục chờ ô chuồng?");
        assertThat(titlesOf(manager)).contains("Có ô chuồng trống cho hàng chờ");
    }
}
