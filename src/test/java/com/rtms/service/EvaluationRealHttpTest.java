package com.rtms.service;

import com.rtms.config.security.JwtService;
import com.rtms.entity.enums.SessionIntensity;
import com.rtms.repository.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Gửi multipart thật qua Tomcat (không dùng MockMvc), đúng dạng lệnh curl trong API_FRONTEND.md:
 * 10 video cộng rating và comment là 12 part, phải được chấp nhận; 11 video bị từ chối bằng 400.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TrainingTestBase.FixedClock.class, FakeCloudinaryService.Config.class})
class EvaluationRealHttpTest {

    @LocalServerPort int port;
    @Autowired FakeCloudinaryService cloud;
    @Autowired JwtService jwt;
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
        fx.create("rh", SessionIntensity.MEDIUM);
    }

    @AfterEach
    void cleanUp() {
        cloud.reset();
        fx.cleanUp();
    }

    @Test
    void tenVideosOverRealHttpAreAcceptedAndElevenAreRefused() throws Exception {
        assertThat(post(11).statusCode()).isEqualTo(400);
        assertThat(cloud.uploaded()).isEmpty();

        var ok = post(10);
        assertThat(ok.statusCode()).as(ok.body()).isEqualTo(200);
        assertThat(cloud.uploaded()).hasSize(10);
        assertThat(ok.body()).contains("videoUrls").contains("https://");
    }

    private HttpResponse<String> post(int videos) throws Exception {
        String boundary = "----rtms" + System.nanoTime();
        var out = new ByteArrayOutputStream();
        field(out, boundary, "rating", "5");
        field(out, boundary, "comment", "Chạy đều");
        for (int i = 0; i < videos; i++) {
            out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"videos\"; filename=\"v" + i
                    + ".mp4\"\r\nContent-Type: video/mp4\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(VideoTestFiles.mp4Bytes());
            out.write("\r\n".getBytes(StandardCharsets.UTF_8));
        }
        out.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        String token = jwt.issue(fx.trainer).value();
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/training-sessions/" + fx.sessionId + "/evaluate"))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray())).build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static void field(ByteArrayOutputStream out, String boundary, String name, String value) throws Exception {
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n")
                .getBytes(StandardCharsets.UTF_8));
    }
}
