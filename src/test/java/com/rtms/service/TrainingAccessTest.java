package com.rtms.service;

import com.rtms.exception.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** TrainingAccess: ai được thao tác giáo án của ngựa nào (các trường hợp 403). */
class TrainingAccessTest extends TrainingTestBase {

    @Test
    void responsibleTrainerPasses() {
        assertThatCode(() -> TrainingAccess.requireResponsibleTrainer(horse, auth(trainer))).doesNotThrowAnyException();
    }

    @Test
    void anotherHeadTrainerIsForbidden() {
        assertThatThrownBy(() -> TrainingAccess.requireResponsibleTrainer(horse, auth(otherTrainer)))
                .isInstanceOf(ApiException.class).hasMessageContaining("phụ trách ngựa này")
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void otherRolesAreNotResponsibleTrainers() {
        assertThatThrownBy(() -> TrainingAccess.requireResponsibleTrainer(horse, auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.FORBIDDEN));
        assertThatThrownBy(() -> TrainingAccess.requireResponsibleTrainer(horse, auth(groom)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void horseWithoutTrainerIsForbiddenForEveryTrainer() {
        horse.setTrainer(null);
        assertThatThrownBy(() -> TrainingAccess.requireResponsibleTrainer(horse, auth(trainer)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void managerOrResponsibleTrainerMayCloseAPlan() {
        assertThatCode(() -> TrainingAccess.requireTrainerOrManager(horse, auth(manager))).doesNotThrowAnyException();
        assertThatCode(() -> TrainingAccess.requireTrainerOrManager(horse, auth(trainer))).doesNotThrowAnyException();
        assertThatThrownBy(() -> TrainingAccess.requireTrainerOrManager(horse, auth(otherTrainer)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void ownerSeesOnlyOwnHorsesAndGroomOnlyHorsesInTheirStalls() {
        assertThatCode(() -> TrainingAccess.checkCanView(horse, auth(owner))).doesNotThrowAnyException();
        assertThatCode(() -> TrainingAccess.checkCanView(horse, auth(groom))).doesNotThrowAnyException();
        assertThatThrownBy(() -> TrainingAccess.checkCanView(horse, auth(otherGroom)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.FORBIDDEN));
        var stranger = user("owner2@flow2.test", com.rtms.entity.enums.RoleCode.HORSE_OWNER);
        assertThatThrownBy(() -> TrainingAccess.checkCanView(horse, auth(stranger)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.FORBIDDEN));
    }
}
