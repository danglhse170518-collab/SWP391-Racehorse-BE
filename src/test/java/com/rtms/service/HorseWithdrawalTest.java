package com.rtms.service;

import com.rtms.config.security.JwtService;
import com.rtms.dto.request.RecordDepartureRequest;
import com.rtms.dto.request.RequestHorseWithdrawal;
import com.rtms.entity.HorseWithdrawal;
import com.rtms.entity.User;
import com.rtms.entity.enums.DepartureType;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.StallStatus;
import com.rtms.entity.enums.PlanStatus;
import com.rtms.entity.enums.TrainingPhase;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseWithdrawalRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class HorseWithdrawalTest extends TrainingTestBase {
    @Autowired HorseWithdrawalService withdrawals;
    @Autowired HorseWithdrawalRepository requests;
    @Autowired HorseDepartureService departures;
    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;

    private String bearer(User user) {
        return "Bearer " + jwt.issue(user).value();
    }

    @Test
    void ownerGivesNoticeWithoutReleasingHorseAndCanCancel() throws Exception {
        String path = "/api/horses/" + horse.getId() + "/withdrawal-requests";
        String list = "/api/horse-withdrawal-requests";
        var other = user("other@withdraw.test", RoleCode.HORSE_OWNER);
        var stall = horse.getStall();
        stall.setStatus(StallStatus.OCCUPIED);
        var plan = plan(horse, TrainingPhase.BASE, TODAY, TODAY.plusDays(35));
        mvc.perform(post(path).header("Authorization", bearer(manager))).andExpect(status().isForbidden());
        mvc.perform(post(path).header("Authorization", bearer(other))).andExpect(status().isNotFound());
        mvc.perform(post(path).header("Authorization", bearer(owner)).contentType("application/json")
                        .content("{\"withdrawalDate\":\"" + TODAY.plusDays(29) + "\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(path).header("Authorization", bearer(owner)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.withdrawalDate").value(TODAY.plusDays(30).toString()))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.readyForHandover").value(false));
        mvc.perform(post(path).header("Authorization", bearer(owner))).andExpect(status().isConflict());
        assertThat(titlesOf(manager)).contains("Yêu cầu rút ngựa mới");
        mvc.perform(get(list).header("Authorization", bearer(manager)).param("status", "PENDING")
                        .param("horseId", horse.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));
        mvc.perform(get(list).header("Authorization", bearer(other)).param("horseId", horse.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get(list).header("Authorization", bearer(groom))).andExpect(status().isForbidden());
        String departure = "/api/horses/" + horse.getId() + "/departure";
        String body = "{\"type\":\"WITHDRAWN\",\"departureDate\":\"" + TODAY + "\"}";
        mvc.perform(post(departure).header("Authorization", bearer(manager)).contentType("application/json").content(body))
                .andExpect(status().isConflict());
        assertThat(horse.getLifeStatus()).isEqualTo(LifeStatus.ACTIVE);
        assertThat(horse.getStall()).isEqualTo(stall);
        assertThat(stall.getStatus()).isEqualTo(StallStatus.OCCUPIED);
        assertThat(plan.getStatus()).isEqualTo(PlanStatus.ACTIVE);

        var request = withdrawals.list(auth(owner), horse.getId(), HorseWithdrawal.Status.PENDING, 0, 20).items().get(0);
        String cancel = path + "/" + request.id() + "/cancel";
        mvc.perform(post(cancel).header("Authorization", bearer(other))).andExpect(status().isNotFound());
        mvc.perform(post(cancel).header("Authorization", bearer(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        mvc.perform(post(departure).header("Authorization", bearer(manager)).contentType("application/json").content(body))
                .andExpect(status().isConflict());
        var next = withdrawals.request(horse.getId(), new RequestHorseWithdrawal(TODAY.plusDays(45), "  Chuyển trại "), auth(owner));
        assertThat(next.withdrawalDate()).isEqualTo(TODAY.plusDays(45));
        assertThat(next.reason()).isEqualTo("Chuyển trại");
        mvc.perform(post(cancel).header("Authorization", bearer(owner))).andExpect(status().isConflict());
    }

    @Test
    void onDayThirtyManagerMayHandOverButCannotBackdateDeparture() throws Exception {
        var request = requests.save(new HorseWithdrawal(horse, TODAY.minusDays(30).atTime(16, 0), TODAY, null));
        assertThat(withdrawals.list(auth(owner), horse.getId(), null, 0, 20).items().get(0).readyForHandover()).isTrue();
        assertThatThrownBy(() -> departures.depart(horse.getId(),
                new RecordDepartureRequest(DepartureType.WITHDRAWN, TODAY.minusDays(1), null), auth(manager)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        String path = "/api/horses/" + horse.getId() + "/departure";
        String body = "{\"type\":\"WITHDRAWN\",\"departureDate\":\"" + TODAY + "\"}";
        mvc.perform(post(path).header("Authorization", bearer(owner)).contentType("application/json").content(body))
                .andExpect(status().isForbidden());
        mvc.perform(post(path).header("Authorization", bearer(manager)).contentType("application/json").content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lifeStatus").value("WITHDRAWN"));
        assertThat(request.getStatus()).isEqualTo(HorseWithdrawal.Status.COMPLETED);
        assertThat(horse.getStall()).isNull();
        assertThat(horse.getDepartedAt()).isEqualTo(TODAY);
        assertThat(withdrawals.list(auth(owner), horse.getId(), null, 0, 20).items().get(0).departedAt()).isEqualTo(TODAY);
    }

    @Test
    void departureForAnotherReasonClosesNoticeAndPreventsNewRequests() {
        withdrawals.request(horse.getId(), new RequestHorseWithdrawal(TODAY.plusDays(30), null), auth(owner));
        departures.depart(horse.getId(), new RecordDepartureRequest(DepartureType.SOLD, TODAY, null), auth(manager));
        assertThat(withdrawals.list(auth(owner), horse.getId(), null, 0, 20).items().get(0).status())
                .isEqualTo(HorseWithdrawal.Status.CLOSED);
        assertThatThrownBy(() -> withdrawals.request(horse.getId(), null, auth(owner)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }
}
