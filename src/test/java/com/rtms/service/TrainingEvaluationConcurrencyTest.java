package com.rtms.service;

import com.rtms.entity.enums.SessionIntensity;
import com.rtms.repository.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static com.rtms.service.VideoTestFiles.mp4;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

/** Hai yêu cầu đánh giá cùng buổi cùng lúc: một thành công, bên thua bị từ chối và xoá asset đã up. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TrainingTestBase.FixedClock.class, FakeCloudinaryService.Config.class})
class TrainingEvaluationConcurrencyTest {

    @Autowired MockMvc mvc;
    @Autowired FakeCloudinaryService cloud;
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
        cloud.reset();
        fx = new FlowConcurrencyFixture(new TransactionTemplate(txm), users, roles, horses, areas, stalls, plans, templates,
                sessions, vitalSigns, alerts, notifications);
        fx.create("ce", SessionIntensity.MEDIUM);
    }

    @AfterEach
    void cleanUp() {
        cloud.reset();
        fx.cleanUp();
    }

    @Test
    void theLosingEvaluationDeletesItsUploadedVideo() throws Exception {
        // Cả hai yêu cầu đều qua kiểm tra sớm và up xong trước khi bên nào lưu đánh giá.
        CountDownLatch bothUploaded = new CountDownLatch(2);
        cloud.afterVideoUpload(a -> {
            bothUploaded.countDown();
            try {
                bothUploaded.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        var principal = new com.rtms.config.security.AuthUser(fx.trainer.getId(), fx.trainer.getEmail(), fx.trainer.getRole().getCode(),
                java.util.Set.of(), false, "t", java.time.Instant.now());
        var token = new UsernamePasswordAuthenticationToken(principal, null, principal.authorities());

        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Future<Integer>> futures = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            int n = i;
            futures.add(pool.submit(() -> mvc.perform(multipart("/api/training-sessions/{id}/evaluate", fx.sessionId)
                            .file(mp4("v" + n + ".mp4")).param("rating", "4").with(authentication(token)))
                    .andReturn().getResponse().getStatus()));
        }
        List<Integer> statuses = new ArrayList<>();
        for (var f : futures) statuses.add(f.get(60, TimeUnit.SECONDS));
        pool.shutdownNow();

        assertThat(statuses.stream().filter(s -> s == 200)).hasSize(1);
        assertThat(statuses.stream().filter(s -> s >= 400 && s < 500)).hasSize(1);
        assertThat(cloud.uploaded()).hasSize(2);
        assertThat(cloud.deleted()).hasSize(1);
        assertThat(cloud.alive()).hasSize(1);

        var stored = fx.tx.execute(s -> sessions.findById(fx.sessionId).orElseThrow().getVideos().stream()
                .map(com.rtms.entity.SessionVideo::getVideoUrl).toList());
        assertThat(stored).containsExactly(cloud.alive().get(0).url());
    }
}
