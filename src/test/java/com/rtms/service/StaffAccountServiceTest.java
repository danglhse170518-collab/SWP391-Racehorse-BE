package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.CreateStaffAccountRequest;
import com.rtms.dto.request.UpdateStaffAccountRequest;
import com.rtms.dto.response.CreatedStaffAccountResponse;
import com.rtms.dto.response.HandoverPreviewResponse;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Quản lý tài khoản nhân viên: tạo, sửa, đặt lại mật khẩu, vô hiệu hoá kèm bàn giao, kích hoạt lại. */
@SpringBootTest
@Transactional
class StaffAccountServiceTest {

    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired StaffProfileRepository profiles;
    @Autowired StableAreaRepository areas;
    @Autowired StallRepository stalls;
    @Autowired HorseRepository horses;
    @Autowired CareTaskRepository careTasks;
    @Autowired NotificationRepository notifications;
    @Autowired AuditLogRepository auditLogs;
    @Autowired PasswordEncoder encoder;
    @Autowired StaffAccountService service;

    User manager, groom, otherGroom, trainer, otherTrainer, owner;
    Stall stall;
    Horse horse;

    @BeforeEach
    void setUp() {
        manager = user("cm@staff.test", RoleCode.CLUB_MANAGER);
        groom = user("groom@staff.test", RoleCode.GROOM);
        otherGroom = user("groom2@staff.test", RoleCode.GROOM);
        trainer = user("ht@staff.test", RoleCode.HEAD_TRAINER);
        otherTrainer = user("ht2@staff.test", RoleCode.HEAD_TRAINER);
        owner = user("owner@staff.test", RoleCode.HORSE_OWNER);
        StableArea area = areas.save(StableArea.builder().name("Khu staff").build());
        stall = stalls.save(Stall.builder().area(area).code("ST-01").groom(groom).build());
        horse = horses.save(Horse.builder().code("HST001").name("Sao Mai").photoUrl("/uploads/h.jpg")
                .sex(HorseSex.MALE).owner(owner).trainer(trainer).stall(stall).lifeStatus(LifeStatus.ACTIVE).build());
    }

    private User user(String email, RoleCode role) {
        return users.save(User.builder().role(roles.findByCode(role).orElseThrow()).fullName("Test " + email)
                .email(email).phone(String.format("097%07d", Math.abs(email.hashCode()) % 10_000_000))
                .passwordHash("x").emailVerified(true).mustChangePassword(false).build());
    }

    private static AuthUser auth(User u) {
        return new AuthUser(u.getId(), u.getEmail(), u.getRole().getCode(), Set.of(), false, "t", Instant.now());
    }

    private static HttpStatus statusOf(Throwable e) {
        return ((ApiException) e).getStatus();
    }

    private CareTask task(LocalDate date, CareTaskStatus status) {
        return careTasks.save(CareTask.builder().horse(horse).groom(groom).taskType(CareTaskType.CLEANING)
                .taskDate(date).status(status).build());
    }

    private CreateStaffAccountRequest create(RoleCode role, String email, String phone, String license) {
        return new CreateStaffAccountRequest(role, "  Nguyễn Văn A  ", email, phone, license, "Nội khoa", 5,
                LocalDate.now().minusYears(1));
    }

    @Test
    void createMakesActiveAccountWithTemporaryPasswordAndProfile() {
        CreatedStaffAccountResponse r = service.create(
                create(RoleCode.VETERINARIAN, " New.Vet@Staff.Test ", "0381234567", "VN-123"), auth(manager));

        assertThat(r.temporaryPassword()).hasSize(12)
                .matches(".*[A-Z].*").matches(".*[a-z].*").matches(".*\\d.*").matches(".*[@#$%&*!?].*");
        User created = users.findById(r.account().id()).orElseThrow();
        assertThat(created.getEmail()).isEqualTo("new.vet@staff.test");
        assertThat(created.getFullName()).isEqualTo("Nguyễn Văn A");
        assertThat(created.isMustChangePassword()).isTrue();
        assertThat(encoder.matches(r.temporaryPassword(), created.getPasswordHash())).isTrue();
        assertThat(profiles.findById(created.getId())).get()
                .satisfies(p -> assertThat(p.getLicenseNumber()).isEqualTo("VN-123"));
        assertThat(r.account().roleName()).isEqualTo("Bác sĩ thú y");
        assertThat(auditLogs.findAll()).anyMatch(a -> "ACCOUNT_CREATE".equals(a.getAction())
                && created.getId().equals(a.getEntityId()));
    }

    @Test
    void createRejectsOwnerRoleMissingLicenseAndDuplicates() {
        assertThatThrownBy(() -> service.create(create(RoleCode.HORSE_OWNER, "o2@staff.test", "0381234560", null),
                auth(manager))).satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> service.create(create(RoleCode.VETERINARIAN, "v2@staff.test", "0381234561", " "),
                auth(manager))).satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> service.create(create(RoleCode.GROOM, "GROOM@staff.test", "0381234562", null),
                auth(manager))).satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
        assertThatThrownBy(() -> service.create(create(RoleCode.GROOM, "g9@staff.test", groom.getPhone(), null),
                auth(manager))).satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));

        service.create(create(RoleCode.VETERINARIAN, "v3@staff.test", "0381234563", "LIC-1"), auth(manager));
        assertThatThrownBy(() -> service.create(create(RoleCode.VETERINARIAN, "v4@staff.test", "0381234564", "lic-1"),
                auth(manager))).satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void updateChangesInfoButNotOwnersAndChecksUniqueness() {
        var updated = service.update(groom.getId(), new UpdateStaffAccountRequest("Trần Văn B", "groom@staff.test",
                "0391112223", null, "Tắm ngựa", 3, null), auth(manager));
        assertThat(updated.fullName()).isEqualTo("Trần Văn B");
        assertThat(updated.phone()).isEqualTo("0391112223");
        assertThat(updated.specialty()).isEqualTo("Tắm ngựa");

        assertThatThrownBy(() -> service.update(groom.getId(), new UpdateStaffAccountRequest("B", "ht@staff.test",
                "0391112223", null, null, null, null), auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
        assertThatThrownBy(() -> service.update(owner.getId(), new UpdateStaffAccountRequest("O", "owner@staff.test",
                "0391112224", null, null, null, null), auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void resetPasswordUnlocksAndRevokesTokens() {
        groom.setFailedLoginCount(5);
        groom.setLockedUntil(java.time.LocalDateTime.now().plusMinutes(5));

        CreatedStaffAccountResponse r = service.resetPassword(groom.getId(), auth(manager));

        assertThat(encoder.matches(r.temporaryPassword(), groom.getPasswordHash())).isTrue();
        assertThat(groom.isMustChangePassword()).isTrue();
        assertThat(groom.getFailedLoginCount()).isZero();
        assertThat(groom.getLockedUntil()).isNull();
        assertThat(groom.getTokensValidAfter()).isNotNull();
        assertThatThrownBy(() -> service.resetPassword(manager.getId(), auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void deactivateGroomHandsOverStallsAndPendingTasksFromToday() {
        CareTask yesterday = task(LocalDate.now().minusDays(1), CareTaskStatus.PENDING);
        CareTask today = task(LocalDate.now(), CareTaskStatus.PENDING);
        CareTask tomorrow = task(LocalDate.now().plusDays(1), CareTaskStatus.PENDING);
        CareTask done = task(LocalDate.now(), CareTaskStatus.DONE);

        HandoverPreviewResponse preview = service.handoverPreview(groom.getId(), auth(manager));
        assertThat(preview.stalls()).containsExactly("ST-01");
        assertThat(preview.pendingCareTasks()).isEqualTo(2);
        assertThat(preview.handoverRequired()).isTrue();
        assertThat(preview.blockers()).isEmpty();
        assertThat(preview.candidates()).extracting(HandoverPreviewResponse.Candidate::id).contains(otherGroom.getId())
                .doesNotContain(groom.getId());

        assertThatThrownBy(() -> service.deactivate(groom.getId(), null, auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> service.deactivate(groom.getId(), trainer.getId(), auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));

        var r = service.deactivate(groom.getId(), otherGroom.getId(), auth(manager));

        assertThat(r.active()).isFalse();
        assertThat(groom.getTokensValidAfter()).isNotNull();
        assertThat(stall.getGroom()).isEqualTo(otherGroom);
        assertThat(today.getGroom()).isEqualTo(otherGroom);
        assertThat(tomorrow.getGroom()).isEqualTo(otherGroom);
        assertThat(yesterday.getGroom()).isEqualTo(groom);
        assertThat(done.getGroom()).isEqualTo(groom);
        assertThat(notifications.findByUser_IdOrderByIdDesc(otherGroom.getId(), PageRequest.of(0, 10)))
                .extracting(Notification::getTitle).contains("Bạn được bàn giao việc");
        assertThatThrownBy(() -> service.deactivate(groom.getId(), otherGroom.getId(), auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void deactivateTrainerMovesResponsibleHorsesAndReactivateDoesNotRestore() {
        service.deactivate(trainer.getId(), otherTrainer.getId(), auth(manager));
        assertThat(horse.getTrainer()).isEqualTo(otherTrainer);

        var r = service.reactivate(trainer.getId(), auth(manager));
        assertThat(r.active()).isTrue();
        assertThat(horse.getTrainer()).isEqualTo(otherTrainer);
        assertThatThrownBy(() -> service.reactivate(trainer.getId(), auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void deactivateBlocksSelfLastManagerAndOwnerWithHorses() {
        assertThatThrownBy(() -> service.deactivate(manager.getId(), null, auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));

        assertThatThrownBy(() -> service.deactivate(owner.getId(), null, auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
        horse.setLifeStatus(LifeStatus.RETIRED);
        assertThat(service.deactivate(owner.getId(), null, auth(manager)).active()).isFalse();

        // Club Manager khác vô hiệu hoá được manager, trừ khi đó là Club Manager cuối cùng đang hoạt động.
        User other = user("cm2@staff.test", RoleCode.CLUB_MANAGER);
        users.findByRole_CodeAndActiveTrue(RoleCode.CLUB_MANAGER).stream()
                .filter(u -> !u.getId().equals(manager.getId()) && !u.getId().equals(other.getId()))
                .forEach(u -> u.setActive(false));
        assertThat(service.deactivate(manager.getId(), null, auth(other)).active()).isFalse();
        assertThat(service.handoverPreview(other.getId(), auth(manager)).blockers())
                .contains("Phải còn ít nhất một Club Manager đang hoạt động.");
    }

    @Test
    void searchFiltersByRoleActiveAndText() {
        var page = service.search(RoleCode.GROOM, true, "GROOM2@STAFF", 0, 20);
        assertThat(page.items()).extracting(a -> a.id()).containsExactly(otherGroom.getId());
        assertThat(service.search(RoleCode.HORSE_OWNER, null, "staff.test", 0, 20).items())
                .extracting(a -> a.id()).contains(owner.getId());
    }
}
