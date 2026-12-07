package com.rtms.service;

import com.rtms.config.security.AuthUser;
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

    User owner, otherOwner, manager;

    @BeforeEach
    void setUp() {
        owner = user("owner@queue.test", RoleCode.HORSE_OWNER);
        otherOwner = user("owner2@queue.test", RoleCode.HORSE_OWNER);
        manager = user("cm@queue.test", RoleCode.CLUB_MANAGER);
        // Hàng chờ của test bắt đầu rỗng.
        admissions.findByStatusOrderByQueuedAtAscIdAsc(AdmissionStatus.WAITING_STALL)
                .forEach(a -> a.setStatus(AdmissionStatus.CANCELLED));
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
        return admissions.save(HorseAdmission.builder().horse(h).status(status).submittedAt(LocalDateTime.now())
                .arrivalDate(status == AdmissionStatus.SCHEDULED ? LocalDate.now().plusDays(1) : null).build());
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
        service.scheduleArrival(auth(manager), a.getId(), LocalDate.now(), null, stall.getId());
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
        var result = service.scheduleArrival(auth(manager), a.getId(), LocalDate.now(), null, null);
        assertThat(result.status()).isEqualTo(AdmissionStatus.WAITING_STALL);
        assertThat(result.queue().reason()).isEqualTo("NO_STALL");
        assertThat(result.arrivalDate()).isNull();
        assertThat(result.reservedStall()).isNull();
    }

    @Test
    void notFitDecisionRejectsDossierAndReleasesStall() {
        User vet = user("vet@queue.test", RoleCode.VETERINARIAN);
        HorseAdmission a = dossier("HQ012", AdmissionStatus.SUBMITTED);
        Stall stall = freeStall("Q-012");
        service.scheduleArrival(auth(manager), a.getId(), LocalDate.now(), null, stall.getId());
        a.setExamRecord(records.save(MedicalRecord.builder().horse(a.getHorse()).vet(vet).examDate(LocalDateTime.now())
                .diagnosis("Viêm gân cấp").build()));

        var r = service.decideExam(auth(vet), a.getId(), false);
        assertThat(r.status()).isEqualTo(AdmissionStatus.REJECTED);
        assertThat(a.getDecisionReason()).contains("Viêm gân cấp");
        assertThat(a.getHorse().getLifeStatus()).isEqualTo(LifeStatus.NOT_ADMITTED);
        assertThat(stall.getStatus()).isEqualTo(StallStatus.AVAILABLE);
        assertThat(titlesOf(owner)).contains("Hồ sơ ngựa bị từ chối");
    }

    @Test
    void ownerCancelsOwnDossierBeforeAdmission() {
        HorseAdmission a = dossier("HQ001", AdmissionStatus.SUBMITTED);
        assertThatThrownBy(() -> service.cancel(auth(otherOwner), a.getId(), null))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.NOT_FOUND));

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
        LocalDate later = LocalDate.now().plusDays(5);
        assertThat(service.reschedule(auth(manager), a.getId(), later).arrivalDate()).isEqualTo(later);
        assertThat(titlesOf(owner)).contains("Đã đổi ngày đưa ngựa đến");

        assertThatThrownBy(() -> service.cancel(auth(manager), a.getId(), " "))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        a.setPapersChecked(true);
        assertThatThrownBy(() -> service.reschedule(auth(manager), a.getId(), later))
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

        LocalDate day = LocalDate.now().plusDays(2);
        assertThatThrownBy(() -> service.scheduleArrival(auth(manager), second.getId(), day, null))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
        assertThatThrownBy(() -> service.scheduleArrival(auth(manager), fresh.getId(), day, ""))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));

        assertThat(service.scheduleArrival(auth(manager), first.getId(), day, null).status())
                .isEqualTo(AdmissionStatus.SCHEDULED);
        assertThat(service.scheduleArrival(auth(manager), fresh.getId(), day, "Ngựa thi đấu gấp").status())
                .isEqualTo(AdmissionStatus.SCHEDULED);
        assertThat(fresh.getSkipReason()).isEqualTo("Ngựa thi đấu gấp");
        assertThat(service.get(auth(owner), second.getId()).queue().position()).isEqualTo(1);
    }

    @Test
    void ownerIsAskedAfterSixtyDaysAndDossierIsCancelledWithoutAnswer() {
        HorseAdmission a = dossier("HQ006", AdmissionStatus.SUBMITTED);
        service.waitInQueue(auth(manager), a.getId(), QueueReason.NO_STALL);
        LocalDateTime now = LocalDateTime.now();

        assertThat(service.runQueueChecks(now).asked()).isZero();
        a.setQueuedAt(now.minusDays(61));
        assertThat(service.runQueueChecks(now).asked()).isEqualTo(1);
        assertThat(titlesOf(owner)).contains("Bạn có muốn tiếp tục chờ ô chuồng?");
        assertThat(service.get(auth(owner), a.getId()).queue().confirmRequestedAt()).isNotNull();

        service.stayInQueue(auth(owner), a.getId());
        assertThat(a.getQueueCheckSentAt()).isNull();
        assertThat(service.runQueueChecks(now.plusDays(10)).asked()).isZero();

        a.setQueueCheckSentAt(now.minusDays(8));
        assertThat(service.runQueueChecks(now).cancelled()).isEqualTo(1);
        assertThat(a.getStatus()).isEqualTo(AdmissionStatus.CANCELLED);
    }
}
