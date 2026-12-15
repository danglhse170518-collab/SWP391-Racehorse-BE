package com.rtms.service;

import com.rtms.dto.request.RecordVitalSignsRequest;
import com.rtms.dto.response.VitalSignResponse;
import com.rtms.entity.enums.SessionIntensity;
import com.rtms.exception.ApiException;
import com.rtms.repository.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

/** Hai bác sĩ nhập sinh hiệu cùng buổi cùng lúc: đúng một thành công, một 409 VITALS_ALREADY_RECORDED, một bộ cảnh báo. */
@SpringBootTest
@Import(TrainingTestBase.FixedClock.class)
class TrainingVitalsConcurrencyTest {

    @Autowired VitalSignService vitalService;
    @Autowired PlatformTransactionManager txm;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired HorseRepository horses;
    @Autowired StableAreaRepository areas;
    @Autowired StallRepository stalls;
    @Autowired TrainingPlanRepository plans;
    @Autowired TrainingPlanTemplateRepository templates;
    @Autowired TrainingSessionRepository sessions;
    @Autowired VitalSignRepository vitalSigns;
    @Autowired ThresholdAlertRepository alerts;
    @Autowired NotificationRepository notifications;

    private FlowConcurrencyFixture fx;

    @BeforeEach
    void setUp() {
        fx = new FlowConcurrencyFixture(new TransactionTemplate(txm), users, roles, horses, areas, stalls, plans, templates,
                sessions, vitalSigns, alerts, notifications);
        fx.create("cv", SessionIntensity.HEAVY);
    }

    @AfterEach
    void cleanUp() {
        fx.cleanUp();
    }

    @Test
    void twoVetsRecordingTheSameSessionLeaveOneRecordAndOneAlertSet() throws Exception {
        var request = new RecordVitalSignsRequest(230, 40, new BigDecimal("38.0"), null, null); // nhịp tim vượt ngưỡng
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Object>> futures = new ArrayList<>();
        for (var vet : List.of(fx.vet, fx.vet2)) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                try {
                    return vitalService.record(fx.sessionId, request, FlowConcurrencyFixture.auth(vet));
                } catch (ApiException e) {
                    return e;
                }
            }));
        }
        ready.await();
        go.countDown();
        List<Object> results = new ArrayList<>();
        for (var f : futures) results.add(f.get(30, TimeUnit.SECONDS));
        pool.shutdownNow();

        assertThat(results.stream().filter(r -> r instanceof VitalSignResponse)).hasSize(1);
        assertThat(results.stream().filter(r -> r instanceof ApiException).map(r -> ((ApiException) r).getCode()))
                .containsExactly("VITALS_ALREADY_RECORDED");
        assertThat(vitalSigns.findBySession_IdOrderByRecordedAtDescIdDesc(fx.sessionId)).hasSize(1);
        assertThat(alerts.countByHorse_IdAndHandledAtIsNull(fx.horseId)).isEqualTo(1);
    }
}
