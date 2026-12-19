package com.rtms.service;

import com.rtms.dto.request.CreateTrainingPlanRequest;
import com.rtms.dto.request.EvaluateSessionRequest;
import com.rtms.dto.request.RecordVitalSignsRequest;
import com.rtms.dto.request.SaveTrainingSessionRequest;
import com.rtms.dto.response.ThresholdAlertResponse;
import com.rtms.dto.response.TrainingPlanResponse;
import com.rtms.dto.response.TrainingSessionResponse;
import com.rtms.dto.response.VitalSignResponse;
import com.rtms.entity.enums.ShiftType;
import com.rtms.entity.enums.SessionIntensity;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.entity.enums.Surface;
import com.rtms.entity.enums.TrainingPhase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Flow 02 – đường đi trọn vẹn: lập giáo án từ giáo án mẫu, xếp buổi (một buổi bị luật từ chối), tập xong, bác sĩ nhập chỉ số
 * vượt ngưỡng, xử lý cảnh báo, đánh giá, job bỏ lỡ và lock enforcer.
 */
class TrainingEndToEndTest extends TrainingTestBase {

    @Autowired TrainingPlanService planService;
    @Autowired TrainingSessionService sessionService;
    @Autowired VitalSignService vitalService;
    @Autowired ThresholdAlertService alertService;
    @Autowired TrainingDashboardService dashboardService;

    private SaveTrainingSessionRequest body(LocalDate date, ShiftType shift, int distance, SessionIntensity intensity) {
        return new SaveTrainingSessionRequest(date, shift, distance, null, Surface.TURF, intensity, groom.getId());
    }

    @Test
    void fullTrainingJourney() {
        LocalDate today = TODAY;

        // 1. lập giáo án từ giáo án mẫu BUILD
        TrainingPlanResponse plan = planService.create(new CreateTrainingPlanRequest(horse.getId(),
                template(TrainingPhase.BUILD).getId(), today, today.plusDays(14), "Tăng sức bền"), auth(trainer));
        assertThat(plan.templateName()).isEqualTo("Tăng tải - Nâng cao");

        // 2. xếp buổi: API chỉ đặt từ ngày mai, nên buổi Nặng của hôm nay đặt thẳng vào DB.
        //    Cự ly vượt giới hạn và buổi Nặng cách buổi Nặng chưa đủ 48 giờ bị từ chối.
        var planEntity = plans.findById(plan.id()).orElseThrow();
        var heavySession = session(planEntity, today, LocalTime.of(8, 0), 1600, SessionIntensity.HEAVY, SessionStatus.PLANNED);
        heavySession.setGroom(groom);
        sessions.save(heavySession);
        Long heavyId = heavySession.getId();
        assertThatThrownBy(() -> sessionService.create(plan.id(), body(THURSDAY, ShiftType.AFTERNOON, 6000, SessionIntensity.LIGHT), auth(trainer)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> sessionService.create(plan.id(), body(THURSDAY, ShiftType.MORNING, 1200, SessionIntensity.HEAVY), auth(trainer)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        TrainingSessionResponse light = sessionService.create(plan.id(), body(THURSDAY, ShiftType.MORNING, 200, SessionIntensity.LIGHT), auth(trainer));
        TrainingSessionResponse later = sessionService.create(plan.id(), body(MONDAY, ShiftType.MORNING, 200, SessionIntensity.HEAVY), auth(trainer));

        // 3. groom đánh dấu đã tập
        sessionService.start(heavyId, auth(groom));
        assertThat(sessionService.complete(heavyId, auth(groom)).status()).isEqualTo(SessionStatus.DONE);

        // 4. bác sĩ nhập chỉ số vượt ngưỡng -> cảnh báo + thông báo
        VitalSignResponse vitals = vitalService.record(heavyId,
                new RecordVitalSignsRequest(235, 60, new BigDecimal("39.0"), null, null), auth(vet));
        assertThat(vitals.alerts()).extracting(ThresholdAlertResponse::metric).hasSize(2);
        assertThat(titlesOf(trainer)).contains("Cảnh báo chỉ số vượt ngưỡng");
        assertThat(dashboardService.dashboard(auth(trainer)).openAlertCount()).isEqualTo(2);

        // 5. xử lý cảnh báo
        vitals.alerts().forEach(a -> assertThat(alertService.handle(a.id(), auth(trainer)).handled()).isTrue());
        assertThat(dashboardService.dashboard(auth(trainer)).openAlertCount()).isZero();

        // 6. đánh giá buổi tập: hai cảnh báo trong 7 ngày -> đề xuất hạ giai đoạn (chỉ thông báo)
        TrainingSessionResponse evaluated = sessionService.evaluate(heavyId,
                new EvaluateSessionRequest(4, "Mệt cuối buổi", List.of("https://video.test/a.mp4")), auth(trainer));
        assertThat(evaluated.rating()).isEqualTo(4);
        assertThat(evaluated.videoUrls()).containsExactly("https://video.test/a.mp4");
        assertThat(titlesOf(trainer)).anyMatch(t -> t.startsWith("Đề xuất hạ giai đoạn"));
        assertThat(planService.get(plan.id(), auth(trainer)).templateName()).isEqualTo("Tăng tải - Nâng cao");

        // 7. job bỏ lỡ: buổi Nhẹ của ngày mai quá hạn
        assertThat(sessionService.markMissed(THURSDAY)).isEqualTo(1);
        assertThat(sessionService.get(light.id(), auth(trainer)).status()).isEqualTo(SessionStatus.MISSED);

        // 8. ngựa bị khoá: lock enforcer huỷ buổi Nặng tương lai
        horse.setTrainingLocked(true);
        horses.save(horse);
        assertThat(sessionService.cancelDemandingSessionsOfLockedHorses()).isEqualTo(1);
        TrainingSessionResponse blocked = sessionService.get(later.id(), auth(trainer));
        assertThat(blocked.status()).isEqualTo(SessionStatus.CANCELED);
        assertThat(blocked.cancelReason()).isNotBlank();
        assertThat(blocked.canceledByName()).isEqualTo("Hệ thống");
        assertThat(dashboardService.fitness(horse.getId(), auth(trainer)).trainingLocked()).isTrue();
    }
}
