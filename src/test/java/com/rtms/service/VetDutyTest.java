package com.rtms.service;

import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.repository.VetShiftRepository;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class VetDutyTest {
    @Test
    void onlyRosteredDoctorReceivesAlertsWithinShiftHours() {
        var shifts = mock(VetShiftRepository.class);
        var day = LocalDate.of(2026, 12, 20);
        var vet = User.builder().role(Role.builder().code(RoleCode.VETERINARIAN).build()).active(true).build();
        vet.setId(2L);
        when(shifts.findByShiftDateAndShiftTypeAndVet_ActiveTrue(day, ShiftType.MORNING))
                .thenReturn(List.of(new VetShift(vet, day, ShiftType.MORNING)));
        var duty = new VetDutyService(shifts, java.time.Clock.systemUTC()) {
            @Override LocalDateTime now() { return day.atTime(8, 0); }
        };
        assertThat(duty.onCall(duty.now(), null)).isSameAs(vet);
        assertThat(duty.onCall(day.atTime(12, 0), null)).isNull();
        assertThat(duty.onCall(day.atTime(17, 0), null)).isNull();
        var primary = User.builder().role(vet.getRole()).active(true).build();
        primary.setId(7L);
        assertThat(duty.onCall(duty.now(), primary)).isSameAs(vet);
        var incident = Incident.builder().horse(Horse.builder().vet(primary).build()).build();
        assertThatThrownBy(() -> duty.requireResponder(incident, 1L))
                .isInstanceOf(com.rtms.exception.ApiException.class);
        duty.requireResponder(incident, 2L);
        assertThat(incident.getDutyVet()).isSameAs(vet);
        when(shifts.findByShiftDateAndShiftTypeAndVet_ActiveTrue(day, ShiftType.MORNING))
                .thenReturn(List.of(new VetShift(vet, day, ShiftType.MORNING), new VetShift(primary, day, ShiftType.MORNING)));
        assertThat(duty.onCall(duty.now(), primary)).isSameAs(primary);
        duty.requireResponder(incident, primary.getId());
        assertThat(incident.getDutyVet()).isSameAs(primary);
    }
}
