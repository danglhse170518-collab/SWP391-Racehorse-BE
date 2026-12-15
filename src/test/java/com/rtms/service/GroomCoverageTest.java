package com.rtms.service;

import com.rtms.dto.request.ApproveGroomLeaveRequest;
import com.rtms.dto.request.ApproveGroomLeaveRequest.CoverAssignment;
import com.rtms.dto.request.AssignHorseGroomRequest;
import com.rtms.dto.request.CreateGroomCoverageRequest;
import com.rtms.dto.request.CreateGroomLeaveRequest;
import com.rtms.dto.request.GroomReturnRequest;
import com.rtms.entity.CareTask;
import com.rtms.entity.Horse;
import com.rtms.entity.User;
import com.rtms.entity.enums.CareTaskStatus;
import com.rtms.entity.enums.CareTaskType;
import com.rtms.entity.enums.CoverageMode;
import com.rtms.entity.enums.GroomLeaveStatus;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.CareTaskRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Groom báo nghỉ, Manager bố trí trực thay; giới hạn 2 ngựa và không trực thay chồng nhau trên một ngựa. */
class GroomCoverageTest extends TrainingTestBase {

    @Autowired GroomLeaveService leaveService;
    @Autowired GroomAssignmentService assignments;
    @Autowired CareTaskRepository careTasks;
    @Autowired StaffAccountService staffAccounts;
    @Autowired IncidentService incidents;
    @org.springframework.test.context.bean.override.mockito.MockitoBean CloudinaryService cloudinary;

    private final LocalDate today = LocalDate.now();

    private CareTask task(Horse h, User g, LocalDate date) {
        return careTasks.save(CareTask.builder().horse(h).groom(g).taskType(CareTaskType.CLEANING).taskDate(date)
                .status(CareTaskStatus.PENDING).build());
    }

    /** Ngựa có ô chuồng do groomOfStall chăm. */
    private Horse horseOf(String code, User groomOfStall) {
        Horse h = horse(code, "Ngựa " + code, 4, HealthStatus.ELIGIBLE);
        h.getStall().setGroom(groomOfStall);
        return h;
    }

    private Long leave(User g) {
        return leaveService.request(new CreateGroomLeaveRequest(today, null, "Ốm"), auth(g)).id();
    }

    @Test
    void approvedLeaveHandsTheHorseAndTodaysTasksToTheSubstituteUntilTheGroomReturns() {
        CareTask pending = task(horse, groom, today);
        Long id = leave(groom);
        assertThat(titlesOf(manager)).contains("Groom báo nghỉ");

        var view = leaveService.get(id, auth(manager));
        assertThat(view.horses()).extracting(h -> h.id()).containsExactly(horse.getId());
        assertThat(view.candidates()).extracting(c -> c.groomId()).contains(otherGroom.getId()).doesNotContain(groom.getId());

        var approved = leaveService.approve(id, new ApproveGroomLeaveRequest(CoverageMode.UNTIL_RETURN, null, null,
                List.of(new CoverAssignment(horse.getId(), otherGroom.getId()))), auth(manager));
        assertThat(approved.status()).isEqualTo(GroomLeaveStatus.APPROVED);
        assertThat(approved.coverages()).singleElement().satisfies(c -> {
            assertThat(c.substituteId()).isEqualTo(otherGroom.getId());
            assertThat(c.primaryGroomId()).isEqualTo(groom.getId());
            assertThat(c.approvedByName()).isEqualTo(manager.getFullName());
            assertThat(c.endDate()).isNull();
        });
        assertThat(assignments.groomOn(horse, today).getId()).isEqualTo(otherGroom.getId());
        assertThat(GroomAssignmentService.caresForToday(horse, otherGroom.getId())).isTrue();
        assertThat(GroomAssignmentService.caresForToday(horse, groom.getId())).isFalse();
        assertThat(pending.getGroom().getId()).isEqualTo(otherGroom.getId());
        assertThat(titlesOf(otherGroom)).contains("Bạn được phân công trực thay");
        CareAccess.checkCanViewHorse(horse, auth(otherGroom)); // Groom trực thay xem và báo sự cố được
        // Tiếp nhận dùng cùng giới hạn (mặc định 2) và đếm cả ngựa đang trực thay.
        assertThat(assignments.limit()).isEqualTo(2);
        assertThat(assignments.loadToday(otherGroom.getId(), null)).isEqualTo(assignments.loadOf(otherGroom.getId(), today, GroomAssignmentService.OPEN_END, null).size());
        assertThat(assignments.loadOf(otherGroom.getId(), today, GroomAssignmentService.OPEN_END, null)).contains(horse.getId());
        assertThat(incidents.reportableHorses(otherGroom.getId())).extracting(h -> h.id()).contains(horse.getId());
        assertThat(incidents.reportableHorses(groom.getId())).extracting(h -> h.id()).doesNotContain(horse.getId());
        // Groom trực thay báo bác sĩ được, và sự cố hiện trong hộp thư của người trực thay.
        org.mockito.Mockito.when(cloudinary.upload(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(true)))
                .thenReturn(new CloudinaryService.Asset("https://res.cloudinary.com/test/image/upload/a.jpg", "rtms/a", "image"));
        var reported = incidents.report(auth(otherGroom), horse.getId(), com.rtms.entity.enums.IncidentType.OTHER,
                "Ngựa bỏ ăn sáng", List.of(new org.springframework.mock.web.MockMultipartFile("photos", "a.jpg", "image/jpeg",
                        new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF})));
        assertThat(incidents.list(auth(otherGroom), null, horse.getId(), null, 0, 20).items())
                .extracting(i -> i.id()).contains(reported.id());

        // Việc đã làm giữ đúng người thực hiện; việc chưa làm trả về Groom chính khi quay lại.
        CareTask done = task(horse, otherGroom, today);
        done.setStatus(CareTaskStatus.DONE);
        leaveService.markReturned(id, new GroomReturnRequest(today), auth(groom));
        assertThat(pending.getGroom().getId()).isEqualTo(groom.getId());
        assertThat(done.getGroom().getId()).isEqualTo(otherGroom.getId());
        assertThat(assignments.groomOn(horse, today).getId()).isEqualTo(groom.getId());
        assertThat(leaveService.get(id, auth(manager)).status()).isEqualTo(GroomLeaveStatus.ENDED);
        assertThat(titlesOf(manager)).contains("Groom quay lại làm việc");
    }

    @Test
    void dayAndUntilDateCoverOnlyThatPeriod() {
        Long id = leave(groom);
        assertThatThrownBy(() -> leaveService.approve(id, new ApproveGroomLeaveRequest(CoverageMode.UNTIL_DATE, null,
                null, List.of(new CoverAssignment(horse.getId(), otherGroom.getId()))), auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        leaveService.approve(id, new ApproveGroomLeaveRequest(CoverageMode.DAY, null, null,
                List.of(new CoverAssignment(horse.getId(), otherGroom.getId()))), auth(manager));
        assertThat(assignments.groomOn(horse, today).getId()).isEqualTo(otherGroom.getId());
        assertThat(assignments.groomOn(horse, today.plusDays(1)).getId()).isEqualTo(groom.getId());
    }

    @Test
    void everyHorseOfTheGroomNeedsASubstitute() {
        horseOf("GC-02", groom);
        Long id = leave(groom);
        assertThatThrownBy(() -> leaveService.approve(id, new ApproveGroomLeaveRequest(CoverageMode.DAY, null, null,
                List.of(new CoverAssignment(horse.getId(), otherGroom.getId()))), auth(manager)))
                .isInstanceOf(ApiException.class).hasMessageContaining("Ngựa GC-02");
    }

    @Test
    void twoCoveragesCannotOverlapOnTheSameHorse() {
        User third = user("groom3@flow2.test", RoleCode.GROOM);
        assignments.cover(new CreateGroomCoverageRequest(horse.getId(), otherGroom.getId(), CoverageMode.UNTIL_DATE,
                today.plusDays(3), "Đi tập huấn"), auth(manager));
        assertThatThrownBy(() -> assignments.cover(new CreateGroomCoverageRequest(horse.getId(), third.getId(),
                CoverageMode.DAY, null, "Đổi người"), auth(manager)))
                .satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo("COVERAGE_OVERLAP"));
    }

    @Test
    void substituteCannotGoOverTwoHorsesCountingOwnAndCoveredHorses() {
        horseOf("GC-11", otherGroom);
        horseOf("GC-12", otherGroom); // otherGroom đã chăm 2 ngựa chính
        assertThatThrownBy(() -> assignments.cover(new CreateGroomCoverageRequest(horse.getId(), otherGroom.getId(),
                CoverageMode.DAY, null, "Ốm"), auth(manager)))
                .satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo("GROOM_LIMIT"));

        User third = user("groom3@flow2.test", RoleCode.GROOM);
        Horse one = horseOf("GC-21", groom);
        assignments.cover(new CreateGroomCoverageRequest(horse.getId(), third.getId(), CoverageMode.UNTIL_RETURN, null, "Ốm"),
                auth(manager));
        assignments.cover(new CreateGroomCoverageRequest(one.getId(), third.getId(), CoverageMode.UNTIL_RETURN, null, "Ốm"),
                auth(manager)); // 2 ngựa trực thay
        Horse another = horseOf("GC-22", otherGroom);
        assertThatThrownBy(() -> assignments.cover(new CreateGroomCoverageRequest(another.getId(), third.getId(),
                CoverageMode.DAY, null, "Ốm"), auth(manager)))
                .satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo("GROOM_LIMIT"));
    }

    @Test
    void managerReassignsHorsesAndSeesGroomsOverTheLimit() {
        horseOf("GC-31", groom);
        horseOf("GC-32", groom); // groom có 3 ngựa từ dữ liệu cũ
        assertThat(assignments.workload(true)).extracting(w -> w.groomId()).contains(groom.getId());

        CareTask pending = task(horse, groom, today);
        var moved = assignments.assignPrimary(horse.getId(), new AssignHorseGroomRequest(otherGroom.getId()), auth(manager));
        assertThat(moved.movedTasks()).isEqualTo(1);
        assertThat(pending.getGroom().getId()).isEqualTo(otherGroom.getId());
        assertThat(horse.getGroom().getId()).isEqualTo(otherGroom.getId());
        assertThat(assignments.workload(true)).extracting(w -> w.groomId()).doesNotContain(groom.getId());

        horseOf("GC-33", otherGroom); // otherGroom: HF2001 + GC-33
        Horse extra = horseOf("GC-34", groom);
        assertThatThrownBy(() -> assignments.assignPrimary(extra.getId(), new AssignHorseGroomRequest(otherGroom.getId()),
                auth(manager))).satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo("GROOM_LIMIT"));
    }

    @Test
    void groomWithHorsesCannotBeDeactivatedBeforeHandingThemOver() {
        horse.setGroom(groom);
        assertThatThrownBy(() -> staffAccounts.deactivate(groom.getId(), otherGroom.getId(), auth(manager)))
                .isInstanceOf(ApiException.class).hasMessageContaining("giao hẳn từng ngựa");
    }

    @Test
    void groomCannotAskForOverlappingLeaveAndSubstituteCannotBeOnLeave() {
        leave(groom);
        assertThatThrownBy(() -> leave(groom))
                .satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo("LEAVE_OVERLAP"));

        Long other = leaveService.request(new CreateGroomLeaveRequest(today, today, "Việc nhà"), auth(otherGroom)).id();
        horseOf("GC-41", otherGroom);
        User third = user("groom3@flow2.test", RoleCode.GROOM);
        leaveService.approve(other, new ApproveGroomLeaveRequest(CoverageMode.DAY, null, null,
                List.of(new CoverAssignment(horses.findAll().stream().filter(h -> "GC-41".equals(h.getCode()))
                        .findFirst().orElseThrow().getId(), third.getId()))), auth(manager));
        assertThatThrownBy(() -> assignments.cover(new CreateGroomCoverageRequest(horse.getId(), otherGroom.getId(),
                CoverageMode.DAY, null, "Ốm"), auth(manager)))
                .satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo("SUBSTITUTE_ON_LEAVE"));
    }
}
