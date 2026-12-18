package com.rtms.service;

import com.rtms.entity.enums.ServicePackage;
import com.rtms.exception.ApiException;
import org.junit.jupiter.api.Test;

import static com.rtms.entity.enums.ServicePackage.ADVANCED;
import static com.rtms.entity.enums.ServicePackage.BASIC;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Luật gói dùng chung (spec package-training-limits): từng điều kiện cho cả hai gói. */
class PackageTrainingRulesTest {

    private static void ok(ServicePackage p, Integer perWeek, Integer minD, Integer maxD, Integer l, Integer m, Integer h, Integer cap) {
        assertThatCode(() -> PackageTrainingRules.validate(p, perWeek, minD, maxD, l, m, h, cap)).doesNotThrowAnyException();
    }

    private static void bad(ServicePackage p, Integer perWeek, Integer minD, Integer maxD, Integer l, Integer m, Integer h, Integer cap,
                            String message) {
        assertThatThrownBy(() -> PackageTrainingRules.validate(p, perWeek, minD, maxD, l, m, h, cap))
                .isInstanceOf(ApiException.class).hasMessageContaining(message);
    }

    @Test
    void distanceBoundsAreInclusiveForBothPackages() {
        for (ServicePackage p : ServicePackage.values()) {
            ok(p, 3, 200, 5000, 70, 30, 0, 3);
            bad(p, 3, 199, 1000, 70, 30, 0, 3, "200 đến 5000");
            bad(p, 3, 1000, 5001, 70, 30, 0, 3, "200 đến 5000");
        }
    }

    @Test
    void minDistanceCannotExceedMax() {
        for (ServicePackage p : ServicePackage.values()) {
            bad(p, 3, 2000, 1000, 70, 30, 0, 3, "tối thiểu không được lớn hơn");
            ok(p, 3, 1000, 1000, 70, 30, 0, 3);
        }
    }

    @Test
    void mixMustTotal100() {
        for (ServicePackage p : ServicePackage.values()) {
            bad(p, 3, 800, 1600, 60, 30, 0, 3, "bằng 100%");
        }
    }

    @Test
    void basicHasNoHeavyButAdvancedMayOrMayNot() {
        bad(BASIC, 3, 800, 1600, 50, 30, 20, 3, "Nhẹ hoặc Vừa");
        ok(BASIC, 3, 800, 1600, 70, 30, 0, 3);
        ok(ADVANCED, 5, 800, 1600, 50, 30, 20, 3);
        ok(ADVANCED, 5, 800, 1600, 70, 30, 0, 3);
    }

    @Test
    void sessionsPerWeekBetween1And14() {
        for (ServicePackage p : ServicePackage.values()) {
            bad(p, 0, 800, 1600, 70, 30, 0, 3, "1 đến 14");
            bad(p, 15, 800, 1600, 70, 30, 0, null, "1 đến 14");
        }
        ok(ADVANCED, 14, 800, 1600, 70, 30, 0, 3);
    }

    @Test
    void basicCapAppliesOnlyToBasicAndNullMeansNoCap() {
        ok(BASIC, 3, 800, 1600, 70, 30, 0, 3);
        bad(BASIC, 4, 800, 1600, 70, 30, 0, 3, "tối đa 3 buổi");
        ok(BASIC, 14, 800, 1600, 70, 30, 0, null);
        ok(ADVANCED, 14, 800, 1600, 70, 30, 0, 3);
    }

    @Test
    void basicViolationDescribesWhyAPlanDoesNotFitBasic() {
        org.assertj.core.api.Assertions.assertThat(PackageTrainingRules.basicViolation(3, 20, 3)).contains("Nặng");
        org.assertj.core.api.Assertions.assertThat(PackageTrainingRules.basicViolation(5, 0, 3)).contains("vượt trần");
        org.assertj.core.api.Assertions.assertThat(PackageTrainingRules.basicViolation(3, 0, 3)).isNull();
        org.assertj.core.api.Assertions.assertThat(PackageTrainingRules.basicViolation(9, 0, null)).isNull();
    }
}
