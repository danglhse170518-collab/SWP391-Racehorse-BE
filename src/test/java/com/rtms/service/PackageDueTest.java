package com.rtms.service;

import com.rtms.dto.request.UpdatePackageSettingsRequest;
import com.rtms.entity.Horse;
import com.rtms.entity.PaymentOrder;
import com.rtms.entity.enums.PackagePaymentStatus;
import jakarta.persistence.EntityManager;
import com.rtms.entity.enums.DepartureType;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.ServicePackage;
import com.rtms.entity.enums.StallStatus;
import com.rtms.exception.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Gói: giá Manager chỉnh, cả hai gói đều đua; sau khi được nhận chủ chọn gói và trả tháng đầu, quá hạn thì bị hủy. */
class PackageDueTest extends TrainingTestBase {

    @Autowired PackageService packages;
    @Autowired PackageDueService due;
    @Autowired PackagePaymentService payments;
    @Autowired EntityManager em;
    @Autowired TestClock clock;
    @MockitoBean PayOsClient payOs;

    @BeforeEach
    void fakePayOs() {
        when(payOs.createLink(anyLong(), anyLong(), anyString(), anyString(), anyString(), anyLong()))
                .thenAnswer(inv -> new PayOsClient.Link("https://pay.payos.vn/web/" + inv.getArgument(0), "QR", "pl"));
    }

    @Test
    void bothPackagesRaceAndManagerSetsLowPrices() {
        var catalog = packages.catalog();
        assertThat(catalog.packages()).allSatisfy(p -> assertThat(p.raceEntry()).isTrue());
        assertThat(catalog.packages()).extracting(p -> p.monthlyFee().intValue()).containsExactly(12_000, 20_000);
        assertThat(catalog.packages().get(0).maxSessionsPerWeek()).isEqualTo(3);
        assertThat(catalog.packages().get(1).maxSessionsPerWeek()).isNull();
        assertThat(catalog.packages()).extracting(p -> p.heavyTraining()).containsExactly(false, true);
        assertThat(catalog.packages()).extracting(p -> p.maxRacesPerMonth()).containsExactly(1, null);
        assertThat(catalog.packages()).extracting(p -> p.routineExamGapDays()).containsExactly(28, null);
        assertThat(catalog.packages()).extracting(p -> p.routineExamIncluded()).containsExactly(true, true);
        assertThat(catalog.packages()).extracting(p -> p.trainingVideos()).containsExactly(false, true);
        assertThat(catalog.packages()).extracting(p -> p.weeklyReport()).containsExactly(false, true);
        assertThat(catalog.packages()).extracting(p -> p.vitalsEverySession()).containsExactly(false, true);
        assertThat(catalog.paymentDueDays()).isEqualTo(3);

        assertThatThrownBy(() -> packages.updateSettings(new UpdatePackageSettingsRequest(15_000, 15_000, 3, 3), auth(manager)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        var updated = packages.updateSettings(new UpdatePackageSettingsRequest(12_000, 19_000, 2, 5, 2), auth(manager));
        assertThat(updated.packages().get(0).maxRacesPerMonth()).isEqualTo(2);
        assertThat(updated.packages()).extracting(p -> p.monthlyFee().intValue()).containsExactly(12_000, 19_000);
        assertThat(updated.packages().get(0).maxSessionsPerWeek()).isEqualTo(2);
        assertThat(updated.paymentDueDays()).isEqualTo(5);
        packages.updateSettings(new UpdatePackageSettingsRequest(10_000, 15_000, 3, 3, 1), auth(manager));
    }

    @Test
    void ownerChoosesPackageAndPaysFirstMonthThenHorseStays() {
        LocalDate today = LocalDate.now();
        horse.setAdmittedAt(today);
        horse.setPackageDueDate(today.plusDays(3));
        horse.setOwner(owner);

        var first = due.choose(horse.getId(), ServicePackage.ADVANCED, auth(owner));
        assertThat(first.amount().intValue()).isEqualTo(20_000);
        assertThat(due.due(auth(owner))).singleElement().satisfies(d -> {
            assertThat(d.dueDate()).isEqualTo(today.plusDays(3));
            assertThat(d.servicePackage()).isEqualTo("ADVANCED");
            assertThat(d.payment().orderCode()).isEqualTo(first.orderCode());
        });
        // Đổi sang gói cơ bản: lệnh mới với giá mới.
        var second = due.choose(horse.getId(), ServicePackage.BASIC, auth(owner));
        assertThat(second.amount().intValue()).isEqualTo(12_000);
        assertThat(second.orderCode()).isNotEqualTo(first.orderCode());
        var original = em.find(PaymentOrder.class, first.orderCode());
        var replacement = em.find(PaymentOrder.class, second.orderCode());
        assertThat(original.getStatus()).isEqualTo(PackagePaymentStatus.EXPIRED);
        assertThat(original.getAmount()).isEqualByComparingTo("20000");
        assertThat(original.getInvoice()).isEqualTo(replacement.getInvoice());
        assertThat(replacement.getInvoice().getTotalAmount()).isEqualByComparingTo("12000");
        assertThat(replacement.getInvoice().getDueDate()).isEqualTo(today.plusDays(3));
        verify(payOs, times(1)).createLink(anyLong(), eq(12_000L), anyString(), anyString(), anyString(), anyLong());

        var stranger = user("stranger.owner@rtms.test", RoleCode.HORSE_OWNER);
        assertThatThrownBy(() -> due.choose(horse.getId(), ServicePackage.BASIC, auth(stranger)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));

        when(payOs.getStatus(second.orderCode())).thenReturn(new PayOsClient.Status("PAID", 12_000, "FT1"));
        assertThat(payments.sync(second.orderCode(), auth(owner)).status()).isEqualTo("PAID");
        assertThat(replacement.getInvoice().getPaidAmount()).isEqualByComparingTo("12000");
        assertThat(original.getPayment()).isNull();
        assertThat(horse.getPackageDueDate()).isNull();
        assertThat(horse.getServicePackage()).isEqualTo(ServicePackage.BASIC);
        assertThat(due.due(auth(owner))).isEmpty();
        assertThat(due.cancelOverdue(today.plusDays(10))).isZero();
        assertThat(horse.getLifeStatus()).isEqualTo(LifeStatus.ACTIVE);
    }

    @Test
    void overdueAdmissionExpiresTheQrWithoutLeavingDebtOrRecordingMoney() {
        var today = LocalDate.now();
        horse.setAdmittedAt(today);
        horse.setPackageDueDate(today.plusDays(3));
        var qr = due.choose(horse.getId(), ServicePackage.BASIC, auth(owner));
        clock.moveTo(today.plusDays(4));
        try {
            assertThat(due.cancelOverdue(today.plusDays(4))).isOne();
        } finally {
            clock.reset();
        }
        em.flush();
        em.clear();
        var order = em.find(PaymentOrder.class, qr.orderCode());
        assertThat(order.getStatus()).isEqualTo(PackagePaymentStatus.EXPIRED);
        assertThat(order.getPayment()).isNull();
        assertThat(order.getInvoice().getPaidAmount()).isZero();
        assertThat(order.getInvoice().getTotalAmount()).isZero();
        assertThat(payments.myFees(auth(owner))).isEmpty();
    }

    @Test
    void horseIsCanceledWhenFirstMonthIsNotPaidInTime() {
        LocalDate today = TODAY;
        Horse late = horse("HPD02", "Trễ hạn", 4, HealthStatus.ELIGIBLE);
        late.setOwner(owner);
        late.setAdmittedAt(today.minusDays(4));
        late.setPackageDueDate(today.minusDays(1));
        var stall = late.getStall();
        stall.setStatus(StallStatus.OCCUPIED);

        assertThatThrownBy(() -> due.choose(late.getId(), ServicePackage.BASIC, auth(owner)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(due.cancelOverdue(today)).isEqualTo(1);
        assertThat(late.getLifeStatus()).isEqualTo(LifeStatus.UNPAID);
        assertThat(late.getDepartureType()).isEqualTo(DepartureType.UNPAID);
        assertThat(late.getStall()).isNull();
        assertThat(late.getPackageDueDate()).isNull();
        assertThat(stall.getStatus()).isEqualTo(StallStatus.AVAILABLE);
        assertThat(notifications.findAll()).anySatisfy(n -> assertThat(n.getTitle()).isEqualTo("Ngựa bị hủy do chưa thanh toán"));
    }
}
