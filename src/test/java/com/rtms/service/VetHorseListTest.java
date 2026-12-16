package com.rtms.service;

import com.rtms.entity.Horse;
import com.rtms.entity.User;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.dto.response.HorseResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Danh sách ngựa của bác sĩ chỉ gồm ngựa mình phụ trách hoặc đang chữa, không phải cả CLB. */
@Transactional
class VetHorseListTest extends TrainingTestBase {

    @Autowired HorseService horseService;

    private List<String> codesSeenBy(User u) {
        return horseService.list(auth(u), null, LifeStatus.ACTIVE, null, null, 0, 100).items().stream()
                .map(HorseResponse::code).filter(c -> c.startsWith("HV")).toList();
    }

    @Test
    void eachVetSeesOnlyTheHorsesTheyCareFor() {
        User otherVet = user("vet2@vetlist.test", RoleCode.VETERINARIAN);
        Horse mine = horse("HV001", "Của bác sĩ 1", 4, HealthStatus.ELIGIBLE);
        Horse theirs = horse("HV002", "Của bác sĩ 2", 5, HealthStatus.ELIGIBLE);
        theirs.setVet(otherVet);
        Horse treated = horse("HV003", "Bác sĩ 1 đang chữa", 6, HealthStatus.INJURED);
        treated.setVet(otherVet);
        record(treated);
        Horse unassigned = horse("HV004", "Chưa có bác sĩ", 4, HealthStatus.ELIGIBLE);
        unassigned.setVet(null);

        assertThat(codesSeenBy(vet)).containsExactlyInAnyOrder(mine.getCode(), treated.getCode(), unassigned.getCode());
        assertThat(codesSeenBy(otherVet)).containsExactlyInAnyOrder(theirs.getCode(), treated.getCode(), unassigned.getCode());
        assertThat(codesSeenBy(manager)).contains(mine.getCode(), theirs.getCode(), treated.getCode());
    }
}
