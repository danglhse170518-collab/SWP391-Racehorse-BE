package com.rtms.service;

import com.rtms.dto.request.RoutineExamRequest;
import com.rtms.entity.enums.HealthStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.math.BigDecimal;
import static org.assertj.core.api.Assertions.assertThat;

class OwnerHealthNotificationTest extends TrainingTestBase {
    @Autowired RoutineExamService exams;

    private void record(HealthStatus status) {
        exams.record(horse.getId(), auth(vet), new RoutineExamRequest(status, BigDecimal.valueOf(450),
                null, null, null, null));
    }

    @Test void alertsOnlyOwnerWhenHealthChanges() {
        String title = "Cập nhật sức khỏe ngựa";
        record(HealthStatus.ELIGIBLE);
        assertThat(titlesOf(owner)).doesNotContain(title);
        record(HealthStatus.MONITORING);
        record(HealthStatus.MONITORING);
        assertThat(titlesOf(owner)).containsOnlyOnce(title);
        assertThat(titlesOf(trainer)).doesNotContain(title);
        assertThat(titlesOf(groom)).doesNotContain(title);
        record(HealthStatus.INJURED);
        assertThat(titlesOf(owner)).filteredOn(title::equals).hasSize(2);
        assertThat(notifications.existsByUser_IdAndLink(owner.getId(), "/horses/" + horse.getId())).isTrue();
    }
}
