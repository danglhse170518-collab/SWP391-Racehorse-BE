package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.WeeklyReportResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.VitalSign;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.ServicePackage;
import com.rtms.entity.enums.SessionIntensity;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.ThresholdAlertRepository;
import com.rtms.repository.TrainingSessionRepository;
import com.rtms.repository.VitalSignRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;

/** Báo cáo tuần của ngựa (quyền lợi gói nâng cao với chủ ngựa). */
@Service
@RequiredArgsConstructor
public class WeeklyReportService {

    private final HorseRepository horses;
    private final TrainingSessionRepository sessions;
    private final VitalSignRepository vitals;
    private final ThresholdAlertRepository alerts;
    private final Clock clock;

    @Transactional(readOnly = true)
    public WeeklyReportResponse report(Long horseId, LocalDate weekOf, AuthUser user) {
        Horse horse = horses.findById(horseId).filter(h -> !h.isDeleted())
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        CareAccess.checkCanViewHorse(horse, user);
        if (user.role() == RoleCode.HORSE_OWNER && horse.effectivePackage() == ServicePackage.BASIC) {
            throw ApiException.forbidden("Báo cáo tuần là quyền lợi của gói nâng cao. Nâng gói để xem.");
        }
        LocalDate start = TrainingRules.weekStart(weekOf == null ? LocalDate.now(clock) : weekOf);
        LocalDate end = start.plusDays(6);
        List<TrainingSession> week = sessions.findOfHorse(horseId, start, end, EnumSet.allOf(SessionStatus.class));
        boolean owner = user.role() == RoleCode.HORSE_OWNER;
        // Chủ ngựa chỉ thấy kết quả buổi DONE đã được HLV đánh giá.
        List<TrainingSession> done = week.stream().filter(s -> s.getStatus() == SessionStatus.DONE)
                .filter(s -> !owner || s.getEvaluatedAt() != null).toList();
        List<VitalSign> measured = done.isEmpty() ? List.of()
                : vitals.findBySession_IdIn(done.stream().map(TrainingSession::getId).toList());
        Double rating = done.stream().map(TrainingSession::getRating).filter(Objects::nonNull)
                .mapToInt(Integer::intValue).average().stream().boxed().findFirst().orElse(null);
        BigDecimal weight = measured.stream().filter(v -> v.getWeightKg() != null)
                .max(Comparator.comparing(VitalSign::getRecordedAt)).map(VitalSign::getWeightKg).orElse(horse.getWeightKg());
        return new WeeklyReportResponse(horse.getId(), horse.getCode(), horse.getName(), horse.effectivePackage().name(),
                start, end,
                count(week, SessionStatus.PLANNED) + count(week, SessionStatus.BLOCKED) + count(week, SessionStatus.IN_PROGRESS),
                done.size(), count(week, SessionStatus.CANCELED), count(week, SessionStatus.MISSED),
                done.stream().map(TrainingSession::getDistanceM).filter(Objects::nonNull).mapToInt(Integer::intValue).sum(),
                intensity(done, SessionIntensity.LIGHT), intensity(done, SessionIntensity.MEDIUM),
                intensity(done, SessionIntensity.HEAVY), rating, measured.size(),
                measured.stream().map(VitalSign::getHeartRateBpm).filter(Objects::nonNull).max(Integer::compare).orElse(null),
                measured.stream().map(VitalSign::getTemperatureC).filter(Objects::nonNull).max(BigDecimal::compareTo).orElse(null),
                measured.stream().map(VitalSign::getSpeedKmh).filter(Objects::nonNull).max(BigDecimal::compareTo).orElse(null),
                alertCount(owner, horseId, done, start, end), weight);
    }

    private int alertCount(boolean owner, Long horseId, List<TrainingSession> done, LocalDate start, LocalDate end) {
        if (!owner) {
            return (int) alerts.countBetween(horseId, start.atStartOfDay(), end.plusDays(1).atStartOfDay());
        }
        if (done.isEmpty()) return 0;
        return (int) alerts.countOfSessions(horseId, done.stream().map(TrainingSession::getId).toList());
    }

    private static int count(List<TrainingSession> list, SessionStatus status) {
        return (int) list.stream().filter(s -> s.getStatus() == status).count();
    }

    private static int intensity(List<TrainingSession> list, SessionIntensity intensity) {
        return (int) list.stream().filter(s -> s.getIntensity() == intensity).count();
    }
}
