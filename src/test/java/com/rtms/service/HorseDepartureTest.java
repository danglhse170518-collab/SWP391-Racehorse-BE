package com.rtms.service;

import com.rtms.dto.request.RecordDepartureRequest;
import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.repository.CareTaskRepository;
import com.rtms.repository.DietPlanRepository;
import com.rtms.repository.PreventiveCareRepository;
import com.rtms.repository.StallAssignmentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** BR-10: ngựa rời trung tâm giải phóng ô chuồng, huỷ việc sắp tới, đóng giáo án, khẩu phần, lịch phòng ngừa. */
class HorseDepartureTest extends TrainingTestBase {

    @Autowired HorseDepartureService service;
    @Autowired CareTaskRepository careTasks;
    @Autowired DietPlanRepository diets;
    @Autowired PreventiveCareRepository preventive;
    @Autowired StallAssignmentRepository assignments;

    @Test
    void departureFreesStallAndCancelsOrClosesEverythingAhead() {
        Stall stall = horse.getStall();
        stall.setStatus(StallStatus.OCCUPIED);
        StallAssignment assignment = assignments.save(StallAssignment.builder().horse(horse).stall(stall)
                .movedInAt(LocalDateTime.now().minusDays(30)).movedBy(manager).reason("Nhập chuồng").build());
        TrainingPlan plan = plan(horse, TrainingPhase.BASE, LocalDate.now().minusDays(3), LocalDate.now().plusDays(20));
        TrainingSession past = session(plan, LocalDate.now().minusDays(1), LocalTime.of(7, 0), 1000,
                SessionIntensity.LIGHT, SessionStatus.PLANNED);
        TrainingSession future = session(plan, LocalDate.now().plusDays(2), LocalTime.of(7, 0), 1000,
                SessionIntensity.LIGHT, SessionStatus.PLANNED);
        CareTask today = careTasks.save(CareTask.builder().horse(horse).groom(groom).taskType(CareTaskType.CLEANING)
                .taskDate(LocalDate.now()).status(CareTaskStatus.PENDING).build());
        CareTask done = careTasks.save(CareTask.builder().horse(horse).groom(groom).taskType(CareTaskType.CLEANING)
                .taskDate(LocalDate.now()).status(CareTaskStatus.DONE).build());
        DietPlan diet = diets.save(DietPlan.builder().horse(horse).proposedBy(trainer).status(DietPlanStatus.ACTIVE).build());
        PreventiveCare vaccine = preventive.save(PreventiveCare.builder().horse(horse).type(PreventiveCare.Type.values()[0])
                .status(PreventiveCare.Status.SCHEDULED).dueDate(LocalDate.now().plusMonths(2)).build());

        var r = service.depart(horse.getId(), new RecordDepartureRequest(DepartureType.SOLD, LocalDate.now(), "Bán cho trại khác"),
                auth(manager));

        assertThat(r.lifeStatus()).isEqualTo("SOLD");
        assertThat(r.freedStall()).isEqualTo(stall.getCode());
        assertThat(horse.getStall()).isNull();
        assertThat(horse.getDepartedAt()).isEqualTo(LocalDate.now());
        assertThat(horse.getDepartureNote()).isEqualTo("Bán cho trại khác");
        assertThat(stall.getStatus()).isEqualTo(StallStatus.AVAILABLE);
        assertThat(assignment.getMovedOutAt()).isNotNull();
        assertThat(future.getStatus()).isEqualTo(SessionStatus.CANCELED);
        assertThat(past.getStatus()).isEqualTo(SessionStatus.PLANNED);
        assertThat(plan.getStatus()).isEqualTo(PlanStatus.CLOSED);
        assertThat(diet.getStatus()).isEqualTo(DietPlanStatus.CLOSED);
        assertThat(vaccine.getStatus()).isEqualTo(PreventiveCare.Status.CANCELED);
        assertThat(careTasks.findById(today.getId())).isEmpty();
        assertThat(careTasks.findById(done.getId())).isPresent();
        assertThat(r.canceledSessions()).isEqualTo(1);
        assertThat(titlesOf(owner)).contains("Ngựa đã rời trung tâm");
        assertThat(titlesOf(groom)).contains("Ngựa đã rời trung tâm");
    }

    @Test
    void departedHorseCannotDepartAgainAndDateMustBeValid() {
        assertThatThrownBy(() -> service.depart(horse.getId(),
                new RecordDepartureRequest(DepartureType.RETIRED, LocalDate.now().plusDays(1), null), auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        horse.setAdmittedAt(LocalDate.now().minusDays(5));
        assertThatThrownBy(() -> service.depart(horse.getId(),
                new RecordDepartureRequest(DepartureType.RETIRED, LocalDate.now().minusDays(10), null), auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));

        service.depart(horse.getId(), new RecordDepartureRequest(DepartureType.DECEASED, LocalDate.now(), null), auth(manager));
        assertThat(horse.getLifeStatus()).isEqualTo(LifeStatus.DECEASED);
        assertThatThrownBy(() -> service.depart(horse.getId(),
                new RecordDepartureRequest(DepartureType.RETIRED, LocalDate.now(), null), auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
    }
}
