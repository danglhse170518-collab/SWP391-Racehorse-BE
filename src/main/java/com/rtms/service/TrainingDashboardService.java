package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.HorseFitnessResponse;
import com.rtms.dto.response.RestrictedHorseResponse;
import com.rtms.dto.response.TrainingDashboardResponse;
import com.rtms.dto.response.ThresholdAlertResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.VitalSign;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.repository.ThresholdAlertRepository;
import com.rtms.repository.TrainingLockRepository;
import com.rtms.repository.TrainingSessionRepository;
import com.rtms.repository.VitalSignRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Flow 02: bảng tổng quan huấn luyện trong ngày và thể trạng huấn luyện của từng ngựa (chỉ đọc). */
@Service
@RequiredArgsConstructor
public class TrainingDashboardService {

    static final int FITNESS_SESSIONS = 10;

    private final TrainingSessionService sessionService;
    private final TrainingSessionRepository sessions;
    private final ThresholdAlertRepository alerts;
    private final TrainingLockRepository locks;
    private final VitalSignRepository vitalSigns;
    private final HorseService horseService;
    private final HorseWeightService weightService;
    private final java.time.Clock clock;

    @Transactional(readOnly = true)
    public TrainingDashboardResponse dashboard(AuthUser user) {
        LocalDate today = LocalDate.now(clock);
        Set<Long> lockedIds = new HashSet<>(locks.openLockedHorseIds());
        // Danh sách rỗng trong mệnh đề IN không hợp lệ trên mọi CSDL: dùng id không tồn tại.
        List<Long> idsParam = lockedIds.isEmpty() ? List.of(-1L) : List.copyOf(lockedIds);
        List<RestrictedHorseResponse> restricted = locks.findRestrictedHorses(idsParam).stream()
                .map(h -> RestrictedHorseResponse.from(h, h.isTrainingLocked() || lockedIds.contains(h.getId()))).toList();
        Long trainerId = user.role() == RoleCode.HEAD_TRAINER ? user.id() : null;
        var open = alerts.search(null, false, trainerId, PageRequest.of(0, 20));
        return new TrainingDashboardResponse(today, sessionService.board(today, user), open.getTotalElements(),
                open.stream().map(ThresholdAlertResponse::from).toList(), restricted);
    }

    @Transactional(readOnly = true)
    public HorseFitnessResponse fitness(Long horseId, AuthUser user) {
        Horse horse = horseService.getById(horseId);
        TrainingAccess.checkCanView(horse, user);
        // Vai trò lấy từ tài khoản đã xác thực. Chủ ngựa chỉ thấy buổi DONE đã được HLV đánh giá, lọc ngay ở truy vấn.
        boolean owner = user.role() == RoleCode.HORSE_OWNER;
        PageRequest firstPage = PageRequest.of(0, FITNESS_SESSIONS);
        List<TrainingSession> recent = owner
                ? sessions.findEvaluatedDoneOfHorse(horseId, firstPage)
                : sessions.findByPlan_Horse_IdAndStatusInOrderBySessionDateDescIdDesc(horseId,
                        List.of(SessionStatus.DONE), firstPage);
        Map<Long, VitalSign> latestVital = recent.isEmpty() ? Map.of()
                : vitalSigns.findBySession_IdIn(recent.stream().map(TrainingSession::getId).toList()).stream()
                .collect(Collectors.toMap(v -> v.getSession().getId(), Function.identity(),
                        (a, b) -> latest(a, b)));
        List<HorseFitnessResponse.SessionFitness> rows = recent.stream().map(s -> {
            VitalSign v = latestVital.get(s.getId());
            return new HorseFitnessResponse.SessionFitness(s.getId(), s.getSessionDate(), s.getIntensity(),
                    s.getIntensity().label(), s.getDistanceM(), s.getRating(), s.getTrainerComment(),
                    v == null ? null : v.getHeartRateBpm(), v == null ? null : v.getTemperatureC(),
                    v == null ? null : v.getRecordedAt(),
                    com.rtms.entity.enums.VitalsStatus.of(s, v != null, java.time.LocalDateTime.now(clock)));
        }).toList();
        boolean locked = horse.isTrainingLocked() || locks.existsByHorse_IdAndLiftedAtIsNull(horseId);
        HorseWeightService.Summary weight = owner ? weightService.summaryForOwner(horse) : weightService.summary(horse);
        HorseWeightService.Reading current = weight.current();
        List<HorseFitnessResponse.WeightReading> weightHistory = weight.history().stream()
                .map(r -> new HorseFitnessResponse.WeightReading(r.date(), r.weightKg(), r.source().name(),
                        r.source().label())).toList();
        return new HorseFitnessResponse(horse.getId(), horse.getCode(), horse.getName(), horse.getHealthStatus(),
                horse.getHealthStatus() == null ? null : horse.getHealthStatus().label(), locked,
                owner ? alerts.countOpenOfEvaluatedSessions(horseId) : alerts.countByHorse_IdAndHandledAtIsNull(horseId), rows,
                current == null ? null : current.weightKg(), current == null ? null : current.date(),
                current == null ? null : current.source().name(), current == null ? null : current.source().label(),
                weight.changeKg(), weight.changePct(), weightHistory,
                horse.getWeightKg(), horse.getWeightKg() == null ? null : horse.getAdmittedAt());
    }

    private static VitalSign latest(VitalSign a, VitalSign b) {
        return Comparator.comparing(VitalSign::getRecordedAt, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(VitalSign::getId).compare(a, b) >= 0 ? a : b;
    }
}
