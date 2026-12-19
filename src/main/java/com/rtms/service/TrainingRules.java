package com.rtms.service;

import com.rtms.entity.Horse;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.SessionIntensity;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.exception.ApiException;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Period;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Các luật khi thêm hoặc dời một buổi tập (BR-12, BR-13, BR-14, BR-15). Hàm thuần: không đọc database, người gọi
 * nạp sẵn các buổi tập của ngựa. Vi phạm thì ném ApiException tiếng Việt; cảnh báo lệch giáo án mẫu thì trả về danh sách.
 */
final class TrainingRules {

    /** Chỉ buổi còn hiệu lực mới tính vào giới hạn: Đã lên lịch và Đã tập (Huỷ/Bỏ lỡ không tính). */
    static final Set<SessionStatus> COUNTED = EnumSet.of(SessionStatus.PLANNED,
            SessionStatus.IN_PROGRESS, SessionStatus.DONE);

    static final int MIN_DISTANCE_M = 200;
    static final int MAX_DISTANCE_M = 5000;
    static final int MAX_SESSIONS_PER_DAY = 2;
    static final int MIN_HOURS_BETWEEN_HEAVY = 48;
    /** Buổi không ghi giờ coi như bắt đầu lúc 08:00 khi tính khoảng nghỉ giữa hai buổi Nặng. */
    static final LocalTime DEFAULT_TIME = LocalTime.of(8, 0);
    /** Chỉ so tỷ lệ Nhẹ/Vừa/Nặng với giáo án mẫu khi giáo án đã có từng này buổi, để khỏi cảnh báo vô nghĩa ở buổi đầu. */
    static final int MIN_SESSIONS_FOR_MIX_WARNING = 5;
    static final int MIX_TOLERANCE_POINTS = 10;
    /** Số lượt mô phỏng tối đa mỗi buổi trước khi cảnh báo (chỉ cảnh báo, không chặn). */
    static final int MAX_RUNS_PER_SESSION = 3;

    private TrainingRules() {
    }

    /** Cảnh báo mềm: chuỗi cho người đọc, mã và dữ liệu cho FE. */
    record Warning(String code, String message, java.util.Map<String, Object> data) {
        com.rtms.dto.response.WarningDetail detail() {
            return new com.rtms.dto.response.WarningDetail(code, data);
        }
    }

    static java.util.Map<String, Object> data(Object... keyValues) {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) m.put((String) keyValues[i], keyValues[i + 1]);
        return m;
    }

    /** Buổi tập đang được thêm/dời. excludeId: id buổi đang dời (để không tự tính chính nó). */
    record Candidate(TrainingPlan plan, LocalDate date, LocalTime time, int distanceM,
                     SessionIntensity intensity, Long excludeId) {
    }

    /** Giới hạn của hệ thống lấy từ system_settings. */
    record Limits(int maxWeeklyIncreasePct, int minAgeHeavyYears) {
    }

    /**
     * Kiểm tra theo thứ tự: ngày, cự ly, tình trạng ngựa, số buổi trong ngày, nghỉ 48h, tải tuần.
     *
     * @param horseSessions mọi buổi của ngựa (mọi giáo án), nên nạp từ thứ Hai tuần trước đến hai ngày sau chủ nhật của tuần đó
     * @param planSessions  mọi buổi của giáo án này (để so tỷ lệ với giáo án mẫu)
     * @return các cảnh báo (rỗng nếu không có); buổi vẫn được lưu
     */
    static List<String> check(Candidate c, Horse horse, boolean locked, List<TrainingSession> horseSessions,
                              List<TrainingSession> planSessions, Limits limits, LocalDate today) {
        return check(c, horse, locked, horseSessions, planSessions, limits, today.atStartOfDay());
    }

    /** Như {@link #check} nhưng biết cả giờ hiện tại để từ chối ca của hôm nay đã bắt đầu. */
    static List<String> check(Candidate c, Horse horse, boolean locked, List<TrainingSession> horseSessions,
                              List<TrainingSession> planSessions, Limits limits, LocalDateTime now) {
        return checkDetailed(c, horse, locked, horseSessions, planSessions, limits, now).stream().map(Warning::message).toList();
    }

    /** Như {@link #check(Candidate, Horse, boolean, List, List, Limits, LocalDateTime)} nhưng trả cảnh báo kèm mã và dữ liệu. */
    static List<Warning> checkDetailed(Candidate c, Horse horse, boolean locked, List<TrainingSession> horseSessions,
                                       List<TrainingSession> planSessions, Limits limits, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        checkDate(c.plan(), c.date(), today);
        requireBookable(c.date(), c.time(), now);
        checkDistance(c.distanceM());
        checkCondition(horse, c.intensity(), locked, c.date(), limits.minAgeHeavyYears());

        List<TrainingSession> others = horseSessions.stream()
                .filter(s -> COUNTED.contains(s.getStatus()))
                .filter(s -> c.excludeId() == null || !c.excludeId().equals(s.getId()))
                .toList();
        checkDaily(c, others);
        checkRest(c, others);
        checkWeekly(c, others, limits.maxWeeklyIncreasePct());
        return warningsDetailed(c, planSessions);
    }

    /** Gói cơ bản: tối đa max buổi (chưa huỷ) trong tuần của buổi mới. */
    /** Gói cơ bản chỉ tập cường độ Nhẹ và Vừa; cường độ Nặng (tốc độ, chuẩn bị đua) thuộc gói nâng cao. */
    static void checkPackageIntensity(Candidate c) {
        if (c.intensity() == com.rtms.entity.enums.SessionIntensity.HEAVY) {
            throw ApiException.badRequest("Gói cơ bản chỉ tập cường độ Nhẹ hoặc Vừa. Nâng lên gói nâng cao để tập cường độ Nặng.");
        }
    }

    static void checkPackageWeekly(Candidate c, List<TrainingSession> horseSessions, int max) {
        LocalDate start = weekStart(c.date());
        long inWeek = horseSessions.stream()
                .filter(s -> COUNTED.contains(s.getStatus()))
                .filter(s -> c.excludeId() == null || !c.excludeId().equals(s.getId()))
                .filter(s -> !s.getSessionDate().isBefore(start) && s.getSessionDate().isBefore(start.plusDays(7)))
                .count();
        if (inWeek >= max) {
            throw ApiException.badRequest("Gói cơ bản tối đa " + max + " buổi tập mỗi tuần. Nâng lên gói nâng cao để tập thêm.");
        }
    }

    // ---- từng luật -----------------------------------------------------------------------------------

    static void checkDate(TrainingPlan plan, LocalDate date, LocalDate today) {
        if (date == null) throw ApiException.badRequest("Vui lòng chọn ngày tập.");
        if (date.isBefore(plan.getStartDate()) || date.isAfter(plan.getEndDate())) {
            throw ApiException.badRequest("Ngày tập phải nằm trong thời gian của giáo án ("
                    + TrainingAccess.date(plan.getStartDate()) + " - " + TrainingAccess.date(plan.getEndDate()) + ").");
        }
        if (date.isBefore(today)) {
            throw ApiException.badRequest("Không thể xếp buổi tập vào ngày đã qua.");
        }
    }

    /**
     * Đặt được mọi ngày (kể cả hôm nay và Chủ nhật) miễn là ca chưa bắt đầu (giờ Việt Nam). Ca không ghi giờ
     * (dữ liệu cũ) coi như bắt đầu lúc 08:00.
     */
    static void requireBookable(LocalDate date, LocalTime shiftStart, LocalDateTime now) {
        if (hasStarted(date, shiftStart, now)) {
            throw ApiException.badRequest("Ca tập này đã bắt đầu hoặc đã qua, chỉ đặt được ca chưa bắt đầu.");
        }
    }

    /** Ca đã bắt đầu khi đã qua ngày tập, hoặc đúng ngày tập và giờ hiện tại không trước giờ bắt đầu ca. */
    static boolean hasStarted(LocalDate date, LocalTime shiftStart, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        if (date.isBefore(today)) return true;
        if (date.isAfter(today)) return false;
        LocalTime start = shiftStart == null ? DEFAULT_TIME : shiftStart;
        return !now.toLocalTime().isBefore(start);
    }

    static boolean hasStarted(TrainingSession session, LocalDateTime now) {
        return hasStarted(session.getSessionDate(), session.getStartTime(), now);
    }

    /** Sửa hoặc dời được khi ca của buổi chưa bắt đầu; từ giờ bắt đầu ca thì khoá. */
    static void requireEditable(TrainingSession session, LocalDateTime now) {
        if (hasStarted(session, now)) {
            throw ApiException.conflict("TRAINING_DAY_LOCKED", "Buổi tập đã khoá vì ca tập đã bắt đầu ("
                    + TrainingAccess.date(session.getSessionDate()) + "), không thể sửa hoặc dời.");
        }
    }

    static void checkDistance(int distanceM) {
        if (distanceM < MIN_DISTANCE_M || distanceM > MAX_DISTANCE_M) {
            throw ApiException.badRequest("Cự ly buổi tập phải từ " + MIN_DISTANCE_M + " đến " + MAX_DISTANCE_M + " m.");
        }
    }

    /** BR-13, BR-14, BR-15 (tuổi): theo tình trạng sức khoẻ, khoá huấn luyện và tuổi của ngựa. */
    static void checkCondition(Horse horse, SessionIntensity intensity, boolean locked, LocalDate date, int minAgeHeavyYears) {
        HealthStatus health = horse.getHealthStatus();
        if (health == HealthStatus.INJURED || health == HealthStatus.QUARANTINE) {
            throw ApiException.badRequest("Ngựa đang ở trạng thái " + health.label() + ", không thể xếp buổi tập.");
        }
        if (intensity.isDemanding() && health == HealthStatus.MONITORING) {
            throw ApiException.badRequest("Ngựa đang ở trạng thái Theo dõi, chỉ được xếp buổi tập Nhẹ.");
        }
        if (intensity.isDemanding() && locked) {
            throw ApiException.badRequest("Ngựa đang bị khoá huấn luyện, chỉ được xếp buổi tập Nhẹ.");
        }
        if (intensity == SessionIntensity.HEAVY && horse.getBirthDate() != null
                && Period.between(horse.getBirthDate(), date).getYears() < minAgeHeavyYears) {
            throw ApiException.badRequest("Ngựa dưới " + minAgeHeavyYears + " tuổi không được tập buổi Nặng.");
        }
    }

    static void checkDaily(Candidate c, List<TrainingSession> others) {
        List<TrainingSession> sameDay = others.stream().filter(s -> s.getSessionDate().equals(c.date())).toList();
        if (sameDay.size() >= MAX_SESSIONS_PER_DAY) {
            throw ApiException.badRequest("Mỗi ngựa chỉ có tối đa " + MAX_SESSIONS_PER_DAY + " buổi tập một ngày.");
        }
        if (c.intensity() == SessionIntensity.HEAVY
                && sameDay.stream().anyMatch(s -> s.getIntensity() == SessionIntensity.HEAVY)) {
            throw ApiException.badRequest("Mỗi ngựa chỉ có tối đa 1 buổi Nặng một ngày.");
        }
    }

    /** Hai buổi Nặng cách nhau ít nhất 48 giờ (ngày + giờ bắt đầu). */
    static void checkRest(Candidate c, List<TrainingSession> others) {
        if (c.intensity() != SessionIntensity.HEAVY) return;
        LocalDateTime start = startOf(c.date(), c.time());
        for (TrainingSession s : others) {
            if (s.getIntensity() != SessionIntensity.HEAVY) continue;
            LocalDateTime other = startOf(s.getSessionDate(), s.getStartTime());
            if (Duration.between(other, start).abs().compareTo(Duration.ofHours(MIN_HOURS_BETWEEN_HEAVY)) < 0) {
                String hint = other.isBefore(start)
                        ? "sớm nhất lúc " + TrainingAccess.dateTime(other.plusHours(MIN_HOURS_BETWEEN_HEAVY))
                        : "chậm nhất lúc " + TrainingAccess.dateTime(other.minusHours(MIN_HOURS_BETWEEN_HEAVY));
                throw ApiException.badRequest("Hai buổi Nặng phải cách nhau ít nhất " + MIN_HOURS_BETWEEN_HEAVY
                        + " giờ (đã có buổi Nặng lúc " + TrainingAccess.dateTime(other) + "); buổi này " + hint + ".");
            }
        }
    }

    /** Tổng cự ly tuần (thứ Hai - chủ nhật) không vượt tuần trước quá maxPct %; bỏ qua nếu tuần trước chưa có buổi nào. */
    static void checkWeekly(Candidate c, List<TrainingSession> others, int maxPct) {
        LocalDate weekStart = weekStart(c.date());
        long previous = distanceBetween(others, weekStart.minusDays(7), weekStart.minusDays(1));
        if (previous == 0) return;
        long thisWeek = distanceBetween(others, weekStart, weekStart.plusDays(6)) + c.distanceM();
        long allowed = previous * (100L + maxPct) / 100L;
        if (thisWeek * 100L > previous * (100L + maxPct)) {
            throw ApiException.badRequest("Tổng cự ly tuần này sẽ là " + thisWeek + " m, vượt mức tối đa " + allowed
                    + " m (tuần trước " + previous + " m, chỉ được tăng tối đa " + maxPct + "%).");
        }
    }

    /**
     * Cảnh báo mềm (không chặn): cự ly ngoài khoảng của giáo án, tỷ lệ Nhẹ/Vừa/Nặng lệch quá 10 điểm (từ 5 buổi),
     * và số buổi trong tuần vượt số buổi/tuần của giáo án. Đọc bộ thông số riêng của giáo án (PlanTargets).
     */
    static List<String> warnings(Candidate c, List<TrainingSession> planSessions) {
        return warningsDetailed(c, planSessions).stream().map(Warning::message).toList();
    }

    static List<Warning> warningsDetailed(Candidate c, List<TrainingSession> planSessions) {
        List<Warning> warnings = new ArrayList<>();
        PlanTargets t = PlanTargets.of(c.plan());
        String label = t.name() == null ? "này" : t.name();

        if (t.minDistanceM() != null && c.distanceM() < t.minDistanceM()
                || t.maxDistanceM() != null && c.distanceM() > t.maxDistanceM()) {
            warnings.add(new Warning("DISTANCE_OUT_OF_RANGE", "Cự ly " + c.distanceM() + " m nằm ngoài khoảng "
                    + t.minDistanceM() + "-" + t.maxDistanceM() + " m của giáo án " + label + ".",
                    data("distanceM", c.distanceM(), "minDistanceM", t.minDistanceM(), "maxDistanceM", t.maxDistanceM())));
        }

        List<TrainingSession> counted = planSessions.stream()
                .filter(s -> COUNTED.contains(s.getStatus()))
                .filter(s -> c.excludeId() == null || !c.excludeId().equals(s.getId())).toList();

        List<SessionIntensity> mix = new ArrayList<>(counted.stream().map(TrainingSession::getIntensity).toList());
        mix.add(c.intensity());
        if (mix.size() >= MIN_SESSIONS_FOR_MIX_WARNING) {
            checkMix(warnings, mix, SessionIntensity.LIGHT, t.lightPct());
            checkMix(warnings, mix, SessionIntensity.MEDIUM, t.mediumPct());
            checkMix(warnings, mix, SessionIntensity.HEAVY, t.heavyPct());
        }

        if (t.sessionsPerWeek() != null && c.date() != null) {
            LocalDate start = weekStart(c.date());
            long inWeek = counted.stream().filter(s -> !s.getSessionDate().isBefore(start)
                    && s.getSessionDate().isBefore(start.plusDays(7))).count() + 1;
            if (inWeek > t.sessionsPerWeek()) {
                warnings.add(new Warning("SESSIONS_PER_WEEK_EXCEEDED", "Tuần này giáo án sẽ có " + inWeek + " buổi, vượt "
                        + t.sessionsPerWeek() + " buổi mỗi tuần của giáo án " + label + ".",
                        data("sessionsInWeek", inWeek, "sessionsPerWeek", t.sessionsPerWeek())));
            }
        }
        return warnings;
    }

    // ---- hỗ trợ --------------------------------------------------------------------------------------

    static LocalDate weekStart(LocalDate d) {
        return d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    static LocalDateTime startOf(LocalDate date, LocalTime time) {
        return date.atTime(time == null ? DEFAULT_TIME : time);
    }

    private static long distanceBetween(List<TrainingSession> sessions, LocalDate from, LocalDate to) {
        return sessions.stream().filter(s -> !s.getSessionDate().isBefore(from) && !s.getSessionDate().isAfter(to))
                .mapToLong(TrainingSession::getDistanceM).sum();
    }

    private static void checkMix(List<Warning> warnings, List<SessionIntensity> mix, SessionIntensity level, Integer templatePct) {
        if (templatePct == null) return;
        long actual = Math.round(100.0 * mix.stream().filter(i -> i == level).count() / mix.size());
        if (Math.abs(actual - templatePct) > MIX_TOLERANCE_POINTS) {
            warnings.add(new Warning("INTENSITY_MIX_OFF", "Tỷ lệ buổi " + level.label() + " trong giáo án là " + actual
                    + "%, giáo án quy định " + templatePct + "%.",
                    data("intensity", level.name(), "actualPct", actual, "targetPct", templatePct)));
        }
    }
}
