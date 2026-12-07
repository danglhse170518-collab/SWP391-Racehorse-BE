package com.rtms.service;

import com.rtms.dto.request.CreateTrainingPlanRequest;
import com.rtms.entity.Horse;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.User;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.TrainingPhase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** HLV, bác sĩ phụ trách ngựa (BR-57) và bàn giao giáo án khi vô hiệu hoá HLV (BR-39). */
class ResponsibleStaffTest extends TrainingTestBase {

    @Autowired ResponsibleStaffService responsibleStaff;
    @Autowired TrainingPlanService planService;
    @Autowired StaffAccountService staffAccounts;

    @BeforeEach
    void onlyFixtureStaffIsActive() {
        for (RoleCode role : new RoleCode[]{RoleCode.HEAD_TRAINER, RoleCode.VETERINARIAN}) {
            users.findByRole_CodeAndActiveTrue(role).stream()
                    .filter(u -> !u.getId().equals(trainer.getId()) && !u.getId().equals(otherTrainer.getId())
                            && !u.getId().equals(vet.getId()))
                    .forEach(u -> u.setActive(false));
        }
    }

    private Horse unassigned(String code) {
        Horse h = horse(code, "Ngựa " + code, 4, HealthStatus.ELIGIBLE);
        h.setTrainer(null);
        h.setVet(null);
        return h;
    }

    @Test
    void admissionPicksLeastLoadedTrainerAndVetWhenManagerLeavesThemEmpty() {
        Horse h = unassigned("HRS001");
        // trainer đã phụ trách `horse` trong fixture, otherTrainer chưa có ngựa nào.
        responsibleStaff.assignOnAdmission(h, null, null, manager);

        assertThat(h.getTrainer()).isEqualTo(otherTrainer);
        assertThat(h.getVet()).isEqualTo(vet);
        assertThat(titlesOf(otherTrainer)).contains("Bạn phụ trách huấn luyện ngựa mới");
        var load = responsibleStaff.workload();
        assertThat(load.trainers()).extracting(s -> s.id()).containsExactlyInAnyOrder(trainer.getId(), otherTrainer.getId());
        assertThat(load.trainers()).allSatisfy(s -> assertThat(s.horses()).isEqualTo(1));
    }

    @Test
    void managerChoiceMustBeAnActiveStaffOfTheRightRole() {
        Horse h = unassigned("HRS002");
        responsibleStaff.assignOnAdmission(h, trainer.getId(), null, manager);
        assertThat(h.getTrainer()).isEqualTo(trainer);

        assertThatThrownBy(() -> responsibleStaff.assignOnAdmission(h, vet.getId(), null, manager))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        otherTrainer.setActive(false);
        assertThatThrownBy(() -> responsibleStaff.change(h.getId(), otherTrainer.getId(), null, manager))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> responsibleStaff.change(h.getId(), null, null, manager))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void assignedTrainerCanCreatePlanAndChangingTrainerMovesActivePlan() {
        Horse h = unassigned("HRS003");
        assertThatThrownBy(() -> planService.create(new CreateTrainingPlanRequest(h.getId(),
                template(TrainingPhase.BASE).getId(), LocalDate.now(), LocalDate.now().plusDays(20), null), auth(trainer)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.FORBIDDEN));

        responsibleStaff.assignOnAdmission(h, trainer.getId(), vet.getId(), manager);
        var created = planService.create(new CreateTrainingPlanRequest(h.getId(), template(TrainingPhase.BASE).getId(),
                LocalDate.now(), LocalDate.now().plusDays(20), null), auth(trainer));
        TrainingPlan plan = plans.findById(created.id()).orElseThrow();

        responsibleStaff.change(h.getId(), otherTrainer.getId(), null, manager);
        assertThat(h.getTrainer()).isEqualTo(otherTrainer);
        assertThat(h.getVet()).isEqualTo(vet);
        assertThat(plan.getTrainer()).isEqualTo(otherTrainer);
    }

    @Test
    void trainersAtTheLimitAreSkippedAndWhenAllAreFullTheHorseMustWait() {
        for (int i = 0; i < 20; i++) plan(horse, TrainingPhase.BASE, LocalDate.now(), LocalDate.now().plusDays(10));
        Horse h = unassigned("HRS004");
        responsibleStaff.assignOnAdmission(h, null, null, manager);
        assertThat(h.getTrainer()).isEqualTo(otherTrainer);
        var full = responsibleStaff.workload().trainers().stream().filter(s -> s.id().equals(trainer.getId())).findFirst().orElseThrow();
        assertThat(full.full()).isTrue();
        assertThat(full.limit()).isEqualTo(20);

        var warnings = responsibleStaff.assignOnAdmission(unassigned("HRS005"), trainer.getId(), null, manager);
        assertThat(warnings).anyMatch(w -> w.contains("đã đạt giới hạn 20"));

        Horse other = horse("HRS006", "Ngựa HRS006", 4, HealthStatus.ELIGIBLE);
        other.setTrainer(otherTrainer);
        for (int i = 0; i < 20; i++) plan(other, TrainingPhase.BASE, LocalDate.now(), LocalDate.now().plusDays(10));
        assertThatThrownBy(() -> responsibleStaff.assignOnAdmission(unassigned("HRS007"), null, null, manager))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void deactivatingTrainerHandsOverHorsesAndRunningPlans() {
        TrainingPlan plan = plan(horse, TrainingPhase.BASE, LocalDate.now(), LocalDate.now().plusDays(20));

        var preview = staffAccounts.handoverPreview(trainer.getId(), auth(manager));
        assertThat(preview.activeTrainingPlans()).isEqualTo(1);
        assertThat(preview.handoverRequired()).isTrue();

        staffAccounts.deactivate(trainer.getId(), otherTrainer.getId(), auth(manager));
        assertThat(horse.getTrainer()).isEqualTo(otherTrainer);
        assertThat(plan.getTrainer()).isEqualTo(otherTrainer);
        User fresh = users.findById(otherTrainer.getId()).orElseThrow();
        assertThat(titlesOf(fresh)).contains("Bạn được bàn giao việc");
    }
}
