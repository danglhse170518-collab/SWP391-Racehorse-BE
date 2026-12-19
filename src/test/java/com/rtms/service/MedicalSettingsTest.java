package com.rtms.service;

import com.rtms.entity.PreventiveCare;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.repository.PreventiveCareRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.time.LocalTime;
import static org.assertj.core.api.Assertions.*;

class MedicalSettingsTest extends TrainingTestBase {
    @Autowired CareTaskSettings settings;
    @Autowired TrainingSessionService training;
    @Autowired PreventiveCareService care;
    @Autowired PreventiveCareRepository repo;
    @Autowired VetTimetableService timetable;

    @Autowired com.rtms.controller.MedicalSettingsController controller;

    @Test void managerAloneCanChangeSettings() {
        var context = org.springframework.security.core.context.SecurityContextHolder.getContext();
        var previous = context.getAuthentication();
        try {
            var config = new CareTaskSettings.Medical(180,90,42,3,3,7,1);
            for (var user : java.util.List.of(vet, groom, trainer, manager)) {
                var principal = auth(user);
                context.setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        principal, null, principal.authorities()));
                if (user == manager) {
                    controller.update(config);
                    assertThat(controller.read()).isEqualTo(config);
                } else {
                    assertThatThrownBy(() -> controller.update(config))
                            .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
                }
            }
        } finally {
            context.setAuthentication(previous);
        }
    }

    @Test void savesAndResetsDayOverrides() {
        var config = new CareTaskSettings.Medical(180, 90, 42, 3, 3, 10, 2);
        settings.saveMedical(config);
        settings.saveMedical(config);
        assertThat(settings.medical()).isEqualTo(config);
        assertThat(settings.nextPreventiveDate(PreventiveCare.Type.VACCINATION, TODAY)).isEqualTo(TODAY.plusDays(180));
        assertThat(settings.nextPreventiveDate(PreventiveCare.Type.DEWORMING, TODAY)).isEqualTo(TODAY.plusDays(90));
        settings.saveMedical(new CareTaskSettings.Medical(null, null, null, 0, 0, 7, 1));
        assertThat(settings.nextPreventiveDate(PreventiveCare.Type.VACCINATION, TODAY)).isEqualTo(TODAY.plusMonths(6));
    }

    @Test void configuredRemindersFireOncePerMilestone() {
        settings.saveMedical(new CareTaskSettings.Medical(null,null,null,0,0,10,2));
        horse.setVet(vet);
        var row = repo.save(PreventiveCare.builder().horse(horse).type(PreventiveCare.Type.VACCINATION)
                .status(PreventiveCare.Status.SCHEDULED).dueDate(TODAY.plusDays(10)).build());
        care.sendReminders(TODAY);
        assertThat(row.getWeekRemindedAt()).isNotNull();
        assertThat(row.getRemindedAt()).isNull();
        care.sendReminders(TODAY.plusDays(8));
        assertThat(row.getRemindedAt()).isNotNull();
        care.sendReminders(TODAY.plusDays(9));
        assertThat(titlesOf(vet)).filteredOn("Lịch chăm sóc dự phòng"::equals).hasSize(2);
    }

    @Test void rejectsInvertedReminders() {
        assertThatThrownBy(() -> settings.saveMedical(new CareTaskSettings.Medical(180,90,42,3,3,1,2)))
                .isInstanceOf(ApiException.class);
    }

    @Test void monitoringAndRestHaveIndependentEndDates() {
        horse.setVet(vet);
        repo.save(PreventiveCare.builder().horse(horse).type(PreventiveCare.Type.VACCINATION)
                .status(PreventiveCare.Status.COMPLETED).dueDate(TODAY).completedAt(TODAY.atTime(LocalTime.NOON))
                .restUntil(THURSDAY).monitorUntil(FRIDAY).build());
        assertThat(repo.existsByHorse_IdAndRestUntilGreaterThanEqualAndCompletedAtBefore(
                horse.getId(), THURSDAY, FRIDAY.atStartOfDay())).isTrue();
        assertThat(repo.existsByHorse_IdAndRestUntilGreaterThanEqualAndCompletedAtBefore(
                horse.getId(), FRIDAY, SATURDAY.atStartOfDay())).isFalse();
        var planned = session(plan(horse, TrainingPhase.BASE, TODAY, MONDAY), TODAY, LocalTime.of(8,0),
                1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        assertThatThrownBy(() -> training.start(planned.getId(), auth(trainer))).hasMessageContaining("nghỉ sau tiêm");
        planned.setStatus(SessionStatus.IN_PROGRESS);
        sessions.save(planned);
        assertThatThrownBy(() -> training.complete(planned.getId(), auth(trainer))).hasMessageContaining("nghỉ sau tiêm");
        assertThat(timetable.week(TODAY, null, auth(vet)).slots().stream()
                .filter(s -> s.tasks().stream().anyMatch(a -> a.type().equals("POST_VACCINATION")))
                .map(s -> s.date())).containsExactly(TODAY, THURSDAY, FRIDAY);
    }
}
