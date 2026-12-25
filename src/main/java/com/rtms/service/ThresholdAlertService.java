package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.ThresholdAlertResponse;
import com.rtms.entity.ThresholdAlert;
import com.rtms.entity.VitalSign;
import com.rtms.entity.enums.AlertMetric;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.repository.VitalSignRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.List;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.ThresholdAlertRepository;
import com.rtms.repository.UserRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/** Flow 02: xem và xử lý cảnh báo chỉ số vượt ngưỡng (BR-17). */
@Service
@RequiredArgsConstructor
public class ThresholdAlertService {

    private final ThresholdAlertRepository alerts;
    private final UserRepository users;
    private final EntityManager em;
    private final VitalSignRepository vitals;
    private final HorseService horses;
    private final LoadAdjustmentService loadAdjustment;

    public record Reading(Long id, Long sessionId, LocalDateTime recordedAt, Integer heartRateBpm, BigDecimal temperatureC) {}

    @Transactional(readOnly = true)
    public List<Reading> readings(Long horseId, AuthUser user) {
        TrainingAccess.requireResponsibleTrainer(horses.getById(horseId), user);
        return vitals.findBySession_Plan_Horse_IdAndSession_StatusOrderByRecordedAtDescIdDesc(
                horseId, SessionStatus.DONE, PageRequest.of(0, 50)).stream()
                .map(v -> new Reading(v.getId(), v.getSession().getId(), v.getRecordedAt(),
                        v.getHeartRateBpm(), v.getTemperatureC())).toList();
    }

    @Transactional
    public ThresholdAlertResponse create(Long vitalSignId, AlertMetric metric, BigDecimal threshold, AuthUser user) {
        var vital = em.find(VitalSign.class, vitalSignId, LockModeType.PESSIMISTIC_WRITE);
        if (vital == null) throw ApiException.notFound("Không tìm thấy sinh hiệu.");
        var session = vital.getSession();
        if (session == null || session.getStatus() != SessionStatus.DONE)
            throw ApiException.badRequest("Chỉ dùng sinh hiệu của buổi tập đã hoàn thành.");
        var horse = session.getPlan().getHorse();
        TrainingAccess.requireResponsibleTrainer(horse, user);
        if (alerts.existsByVitalSign_IdAndMetric(vitalSignId, metric))
            throw ApiException.conflict("Chỉ số của lần đo này đã có cảnh báo.");
        var value = switch (metric) {
            case HEART_RATE -> BigDecimal.valueOf(vital.getHeartRateBpm());
            case TEMPERATURE -> vital.getTemperatureC();
        };
        checkThreshold(value, threshold);
        var alert = alerts.save(ThresholdAlert.builder().vitalSign(vital).horse(horse).metric(metric)
                .value(value).threshold(threshold).createdBy(user.id()).build());
        loadAdjustment.evaluate(horse);
        return ThresholdAlertResponse.from(alert);
    }

    private void checkThreshold(BigDecimal value, BigDecimal threshold) {
        if (threshold.signum() <= 0 || threshold.compareTo(value) >= 0)
            throw ApiException.badRequest("Ngưỡng phải lớn hơn 0 và thấp hơn số đo thực tế.");
    }

    private ThresholdAlert lock(Long id) {
        var alert = em.find(ThresholdAlert.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (alert == null) throw ApiException.notFound("Không tìm thấy cảnh báo.");
        return alert;
    }

    private ThresholdAlert editable(Long id, AuthUser user) {
        var alert = lock(id);
        TrainingAccess.requireResponsibleTrainer(alert.getHorse(), user);
        if (!user.id().equals(alert.getCreatedBy()))
            throw ApiException.forbidden("Chỉ được sửa hoặc xóa cảnh báo tự tạo.");
        if (alert.getHandledAt() != null) throw ApiException.conflict("Cảnh báo đã được xử lý.");
        return alert;
    }

    @Transactional
    public ThresholdAlertResponse edit(Long id, BigDecimal threshold, AuthUser user) {
        var alert = editable(id, user);
        checkThreshold(alert.getValue(), threshold);
        alert.setThreshold(threshold);
        return ThresholdAlertResponse.from(alert);
    }

    @Transactional
    public void delete(Long id, AuthUser user) {
        alerts.delete(editable(id, user));
    }

    /** Chưa xử lý lên đầu, mới nhất trước. handled: null = tất cả. */
    @Transactional(readOnly = true)
    public PageResponse<ThresholdAlertResponse> list(Long horseId, Boolean handled, int page, int size) {
        var result = alerts.search(horseId, handled, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
        return PageResponse.of(result, ThresholdAlertResponse::from);
    }

    /** Bác sĩ thú y hoặc Head Trainer phụ trách ngựa đánh dấu đã xử lý; mỗi cảnh báo chỉ xử lý một lần. */
    @Transactional
    public ThresholdAlertResponse handle(Long id, AuthUser user) {
        ThresholdAlert alert = lock(id);
        if (user.role() == RoleCode.HEAD_TRAINER) {
            TrainingAccess.requireResponsibleTrainer(alert.getHorse(), user);
        } else if (user.role() != RoleCode.VETERINARIAN) {
            throw ApiException.forbidden("Chỉ Head Trainer phụ trách hoặc bác sĩ thú y mới xử lý được cảnh báo.");
        }
        if (alert.getHandledAt() != null) {
            throw ApiException.conflict("Cảnh báo này đã được xử lý.");
        }
        alert.setHandledBy(users.getReferenceById(user.id()));
        alert.setHandledAt(LocalDateTime.now());
        return ThresholdAlertResponse.from(alert);
    }
}
