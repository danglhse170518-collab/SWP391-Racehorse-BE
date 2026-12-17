package com.rtms.config;

import com.rtms.repository.HorseRepository;
import com.rtms.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {"app.seed.clean-roster=true", "spring.datasource.url=jdbc:h2:mem:roster;MODE=MySQL"})
@Transactional
class CleanRosterTest {
    @Autowired DataInitializer initializer;
    @Autowired UserRepository users;
    @Autowired HorseRepository horses;

    @Autowired com.rtms.service.VetTimetableService timetable;

    @Autowired com.rtms.service.GroomTimetableService groomSchedule;
    @Autowired com.rtms.repository.PreventiveCareRepository preventive;
    @Autowired com.rtms.repository.CareTaskRepository tasks;

    @Test
    void groomWeekIsPersonalAndReadOnly() {
        var tomorrow = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(1);
        long before = tasks.count();
        for (int i = 1; i <= 6; i++) {
            var groom = users.findByEmailIgnoreCase("groom" + i + "@rtms.local").orElseThrow();
            var actor = new com.rtms.config.security.AuthUser(groom.getId(), groom.getEmail(), groom.getRole().getCode(),
                    java.util.Set.of(), false, null, null);
            var week = groomSchedule.week(tomorrow, null, actor);
            assertThat(week.days()).hasSize(7);
            var day = week.days().get(tomorrow.getDayOfWeek().getValue() - 1);
            assertThat(day.horses()).hasSize(2);
            assertThat(day.tasks().stream().filter(t -> t.type().equals("CLEANING"))).hasSize(2);
            assertThat(day.tasks().stream().filter(t -> t.type().equals("OBSERVATION"))).hasSize(4);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> groomSchedule.week(tomorrow, -1L, actor))
                    .isInstanceOf(com.rtms.exception.ApiException.class);
        }
        assertThat(tasks.count()).isEqualTo(before);
    }

    @Test
    void vaccinesAreVisibleOnTheirOwnDoctorsSchedule() {
        initializer.run(null);
        assertThat(preventive.count()).isEqualTo(12);
        for (var v : preventive.findAll()) {
            var vet = v.getHorse().getVet();
            var actor = new com.rtms.config.security.AuthUser(vet.getId(), vet.getEmail(), vet.getRole().getCode(),
                    java.util.Set.of(), false, null, null);
            assertThat(v.getDueDate().getDayOfWeek()).isNotEqualTo(java.time.DayOfWeek.SUNDAY);
            var week = timetable.week(v.getDueDate(), null, actor);
            assertThat(week.slots().stream().filter(s -> !s.onDuty() && s.date().equals(v.getDueDate()))
                    .flatMap(s -> s.tasks().stream()).filter(t -> t.type().equals("VACCINATION")
                            && v.getId().equals(t.sourceId()) && t.horse().id().equals(v.getHorse().getId()))).hasSize(1);
        }
    }

    @Test
    void onlyFlaggedHorseAppearsOnMonitoringCards() {
        var vet = users.findByEmailIgnoreCase("vet1@rtms.local").orElseThrow();
        var actor = new com.rtms.config.security.AuthUser(vet.getId(), vet.getEmail(), vet.getRole().getCode(),
                java.util.Set.of(), false, null, null);
        var horse = horses.findAll().stream().filter(h -> h.getVet().getId().equals(vet.getId())).findFirst().orElseThrow();
        horse.setTreatmentFollowUp(true);
        var date = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).plusWeeks(1);
        var week = timetable.week(date, null, actor);
        assertThat(week.patients()).singleElement().satisfies(p -> assertThat(p.id()).isEqualTo(horse.getId()));
        assertThat(week.slots().stream().flatMap(s -> s.tasks().stream()).filter(t -> t.type().equals("PRIMARY_CARE")))
                .hasSize(6).allMatch(t -> t.horse().id().equals(horse.getId()));
        horse.setTreatmentFollowUp(false);
        assertThat(timetable.week(date, null, actor).patients()).isEmpty();
    }

    @Test
    void restartKeepsOneTeamPerHorse() {
        initializer.run(null);
        assertThat(users.count()).isEqualTo(19);
        var roster = horses.findAll();
        assertThat(roster).hasSize(12);
        for (int i = 1; i <= 4; i++) {
            var vet = users.findByEmailIgnoreCase("vet" + i + "@rtms.local").orElseThrow();
            var actor = new com.rtms.config.security.AuthUser(vet.getId(), vet.getEmail(), vet.getRole().getCode(),
                    java.util.Set.of(), false, null, null);
            var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
            var week = timetable.week(today, null, actor);
            assertThat(week.patients()).isEmpty();
            assertThat(week.slots().stream().flatMap(s -> s.tasks().stream()))
                    .noneMatch(task -> task.type().equals("PRIMARY_CARE"));
            assertThat(week.slots()).hasSize(14);
            assertThat(week.slots().stream().filter(s -> s.onDuty()).count()).isEqualTo(i == 1 ? 5 : 3);
            assertThat(week.slots().stream().skip(12).flatMap(s -> s.tasks().stream()))
                    .allMatch(t -> t.type().equals("ALERT_DUTY"));
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> timetable.week(today, -1L, actor))
                    .isInstanceOf(com.rtms.exception.ApiException.class);
        }
        for (String property : new String[]{"stall", "microchipId"}) {
            assertThat(roster).extracting(property).doesNotContainNull().doesNotHaveDuplicates();
        }
    }
}
