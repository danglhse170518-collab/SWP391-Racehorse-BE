package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.RecordVitalSignsRequest;
import com.rtms.dto.response.PendingVitalSessionResponse;
import com.rtms.dto.response.ThresholdAlertResponse;
import com.rtms.dto.response.VitalSignResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.ThresholdAlert;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.User;
import com.rtms.entity.VitalSign;
import com.rtms.entity.enums.AlertMetric;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.exception.ApiException;
import com.rtms.repository.ThresholdAlertRepository;
import com.rtms.repository.TrainingSessionRepository;
import com.rtms.repository.UserRepository;
import com.rtms.repository.VitalSignRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Flow 02: bác sĩ thú y nhập chỉ số sau buổi tập (BR-16) và bộ kiểm tra ngưỡng (BR-17), chạy ngay trong
 * transaction lưu chỉ số để thông báo và cảnh báo được lưu cùng lúc.
 */
@Service
@RequiredArgsConstructor
public class VitalSignService {

    static final int MIN_HEART_RATE = 20, MAX_HEART_RATE = 250;
    static final int MIN_RESPIRATORY = 4, MAX_RESPIRATORY = 150;
    static final BigDecimal MIN_TEMPERATURE = new BigDecimal("35.0"), MAX_TEMPERATURE = new BigDecimal("42.0");
    static final BigDecimal MAX_SPEED = new BigDecimal("90"), MAX_WEIGHT = new BigDecimal("1500");
    /** Hạn nhập chỉ số sau buổi Vừa/Nặng (BR-16). */
    static final Duration ENTRY_WINDOW = Duration.ofHours(24);
    /** Nhắc lần hai khi còn ít hơn khoảng này là hết hạn nhập. */
    static final Duration REMIND_BEFORE_DEADLINE = Duration.ofHours(4);
    private static final String LINK_ALERTS = "/training/alerts";

    private final TrainingSessionRepository sessions;
    private final VitalSignRepository vitalSigns;
    private final ThresholdAlertRepository alerts;
    private final TrainingSettings settings;
    private final NotificationService notificationService;
    private final UserRepository users;
    private final LoadAdjustmentService loadAdjustment;
    private final TrainingNotifier notifier;
    private final java.time.Clock clock;

    @Transactional
    public VitalSignResponse record(Long sessionId, RecordVitalSignsRequest request, AuthUser user) {
        if (user.role() != RoleCode.VETERINARIAN) {
            throw ApiException.forbidden("Chỉ bác sĩ thú y mới nhập được chỉ số sinh tồn.");
        }
        TrainingSession session = sessions.findByIdForUpdate(sessionId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy buổi tập."));
        if (session.getStatus() != SessionStatus.DONE) {
            throw ApiException.badRequest("Chỉ nhập chỉ số cho buổi tập đã tập xong.");
        }
        if (vitalSigns.existsBySession_Id(sessionId)) {
            throw ApiException.conflict("VITALS_ALREADY_RECORDED", "Buổi tập này đã có chỉ số sinh tồn, không nhập lại được.");
        }
        checkEntryWindow(session);
        validate(request);

        User vet = users.getReferenceById(user.id());
        BigDecimal temperature = request.temperatureC().setScale(1, RoundingMode.HALF_UP);
        VitalSign vital = vitalSigns.save(VitalSign.builder().session(session).recordedBy(vet)
                .heartRateBpm(request.heartRateBpm()).respiratoryRate(request.respiratoryRate()).temperatureC(temperature)
                .speedKmh(scale(request.speedKmh())).weightKg(scale(request.weightKg())).build());

        Horse horse = session.getPlan().getHorse();
        List<ThresholdAlertResponse> raised = checkThresholds(vital, horse);
        if (!raised.isEmpty()) {
            loadAdjustment.evaluate(horse);
        } else if (horse.getTrainer() != null) {
            notificationService.notify(horse.getTrainer(), "Kết quả sinh hiệu sau tập",
                    horse.getName() + " · Buổi tập ngày " + TrainingAccess.date(session.getSessionDate())
                            + " · Nhịp tim " + vital.getHeartRateBpm() + " bpm · Thân nhiệt " + temperature + " °C.",
                    LINK_ALERTS);
        }
        return VitalSignResponse.from(vital, raised);
    }

    @Transactional(readOnly = true)
    public PageResponse<VitalSignResponse> trainerResults(Long horseId, boolean alertsOnly, int page, int size, AuthUser user) {
        if (user.role() != RoleCode.HEAD_TRAINER) {
            throw ApiException.forbidden("Chỉ dành cho HLV phụ trách.");
        }
        var results = vitalSigns.trainerResults(user.id(), horseId, alertsOnly,
                PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size))));
        var ids = results.getContent().stream().map(VitalSign::getId).toList();
        var warnings = ids.isEmpty() ? List.<ThresholdAlert>of() : alerts.findByVitalSign_IdInAndCreatedByIsNullOrderByIdAsc(ids);
        var byReading = warnings.stream()
                .filter(a -> a.getHorse().getId().equals(a.getVitalSign().getSession().getPlan().getHorse().getId()))
                .map(ThresholdAlertResponse::from).collect(Collectors.groupingBy(ThresholdAlertResponse::vitalSignId));
        return PageResponse.of(results, v -> VitalSignResponse.from(v, byReading.getOrDefault(v.getId(), List.of())));
    }

    /** Danh sách buổi Vừa/Nặng đang chờ bác sĩ nhập chỉ số (còn trong 24 giờ), cũ nhất trước để làm gấp trước. */
    @Transactional
    public List<PendingVitalSessionResponse> pending(AuthUser user) {
        if (user.role() != RoleCode.VETERINARIAN) {
            throw ApiException.forbidden("Chỉ bác sĩ thú y mới xem được danh sách chờ nhập chỉ số.");
        }
        return sessions.findAwaitingVitals(LocalDateTime.now(clock).minus(ENTRY_WINDOW), user.id()).stream()
                .peek(TrainingSession::resolvePackageAtCompletion)
                .map(s -> PendingVitalSessionResponse.from(s, s.getCompletedAt().plus(ENTRY_WINDOW))).toList();
    }

    /** Nhắc lần hai: buổi Vừa/Nặng còn chưa đến {@link #REMIND_BEFORE_DEADLINE} nữa là hết hạn mà chưa có chỉ số. Mỗi buổi nhắc một lần. */
    @Transactional
    public int remindExpiringVitals(LocalDateTime now) {
        LocalDateTime from = now.minus(ENTRY_WINDOW);
        LocalDateTime to = now.minus(ENTRY_WINDOW.minus(REMIND_BEFORE_DEADLINE));
        int sent = 0;
        for (TrainingSession s : sessions.findAwaitingVitalsCompletedBetween(from, to)) {
            Horse horse = s.getPlan().getHorse();
            LocalDateTime deadline = s.getCompletedAt().plus(ENTRY_WINDOW);
            String title = "Sắp hết hạn nhập chỉ số cho " + horse.getName() + " (buổi " + TrainingAccess.date(s.getSessionDate())
                    + ", id " + s.getId() + ")";
            String content = "Buổi tập " + s.getIntensity().label().toLowerCase() + " của " + horse.getName()
                    + " chưa có chỉ số. Hạn nhập cuối: " + deadline.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy")) + ".";
            if (notifier.notifyOnce(horse.getVet(), title, content, "/training/pending-vitals", s.getCompletedAt())) sent++;
        }
        return sent;
    }

    /** Buổi Vừa/Nặng và mọi buổi của gói nâng cao: chỉ nhập trong 24 giờ sau khi xong; buổi Nhẹ gói cơ bản nhập lúc nào cũng được. */
    private void checkEntryWindow(TrainingSession session) {
        if (!session.vitalsRequired()) return;
        LocalDateTime doneAt = session.vitalsAnchor();
        if (LocalDateTime.now(clock).isAfter(doneAt.plus(ENTRY_WINDOW))) {
            throw ApiException.badRequest("Đã quá 24 giờ kể từ khi buổi tập kết thúc, không thể nhập chỉ số nữa. "
                    + "Vui lòng báo Club Manager để được xem xét.");
        }
    }

    private void validate(RecordVitalSignsRequest r) {
        if (r.heartRateBpm() < MIN_HEART_RATE || r.heartRateBpm() > MAX_HEART_RATE) {
            throw ApiException.badRequest("Nhịp tim phải từ " + MIN_HEART_RATE + " đến " + MAX_HEART_RATE + " nhịp/phút.");
        }
        if (r.respiratoryRate() != null && (r.respiratoryRate() < MIN_RESPIRATORY || r.respiratoryRate() > MAX_RESPIRATORY)) {
            throw ApiException.badRequest("Nhịp thở phải từ " + MIN_RESPIRATORY + " đến " + MAX_RESPIRATORY + " lần/phút.");
        }
        if (r.temperatureC().compareTo(MIN_TEMPERATURE) < 0 || r.temperatureC().compareTo(MAX_TEMPERATURE) > 0) {
            throw ApiException.badRequest("Thân nhiệt phải từ 35,0 đến 42,0 °C.");
        }
        if (r.speedKmh() != null && (r.speedKmh().signum() <= 0 || r.speedKmh().compareTo(MAX_SPEED) > 0)) {
            throw ApiException.badRequest("Tốc độ phải lớn hơn 0 và không quá " + MAX_SPEED + " km/h.");
        }
        if (r.weightKg() != null && (r.weightKg().signum() <= 0 || r.weightKg().compareTo(MAX_WEIGHT) > 0)) {
            throw ApiException.badRequest("Cân nặng phải lớn hơn 0 và không quá " + MAX_WEIGHT + " kg.");
        }
    }

    /** BR-17: mỗi chỉ số vượt ngưỡng tạo một cảnh báo và báo cho Head Trainer phụ trách và bác sĩ thú y của ngựa. */
    private List<ThresholdAlertResponse> checkThresholds(VitalSign vital, Horse horse) {
        List<ThresholdAlert> raised = new ArrayList<>();
        BigDecimal maxHeartRate = BigDecimal.valueOf(settings.maxHeartRateBpm());
        BigDecimal heartRate = BigDecimal.valueOf(vital.getHeartRateBpm());
        if (heartRate.compareTo(maxHeartRate) > 0) {
            raised.add(alert(vital, horse, AlertMetric.HEART_RATE, heartRate, maxHeartRate));
        }
        BigDecimal maxTemperature = settings.maxTemperatureC();
        if (vital.getTemperatureC().compareTo(maxTemperature) > 0) {
            raised.add(alert(vital, horse, AlertMetric.TEMPERATURE, vital.getTemperatureC(), maxTemperature));
        }
        raised.forEach(a -> notifyAlert(a, horse));
        return raised.stream().map(ThresholdAlertResponse::from).toList();
    }

    private ThresholdAlert alert(VitalSign vital, Horse horse, AlertMetric metric, BigDecimal value, BigDecimal threshold) {
        return alerts.save(ThresholdAlert.builder().vitalSign(vital).horse(horse).metric(metric)
                .value(value.setScale(1, RoundingMode.HALF_UP)).threshold(threshold.setScale(1, RoundingMode.HALF_UP)).build());
    }

    private void notifyAlert(ThresholdAlert a, Horse horse) {
        String content = "Ngựa " + horse.getName() + ": " + a.getMetric().label().toLowerCase() + " "
                + a.getValue().stripTrailingZeros().toPlainString() + " " + a.getMetric().unit() + " vượt ngưỡng "
                + a.getThreshold().stripTrailingZeros().toPlainString() + " " + a.getMetric().unit() + ".";
        if (horse.getTrainer() != null) notificationService.notify(horse.getTrainer(), "Cảnh báo chỉ số vượt ngưỡng", content, LINK_ALERTS);
        if (horse.getVet() != null) notificationService.notify(horse.getVet(), "Cảnh báo chỉ số vượt ngưỡng", content, LINK_ALERTS);
    }

    private static BigDecimal scale(BigDecimal v) {
        return v == null ? null : v.setScale(1, RoundingMode.HALF_UP);
    }
}
