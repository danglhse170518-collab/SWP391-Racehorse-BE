package com.rtms.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.SaveSimulationBatchRequest;
import com.rtms.dto.response.TrainingSimulationResponses.*;
import com.rtms.entity.Horse;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.TrainingSimulationPoint;
import com.rtms.entity.TrainingSimulationRun;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.entity.enums.SimulationRunStatus;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.TrainingSimulationPointRepository;
import com.rtms.repository.TrainingSimulationRunRepository;
import com.rtms.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Lưu và phát lại mô phỏng buổi tập. Mô phỏng chỉ ghi vào hai bảng riêng, không đổi trạng thái buổi, sinh hiệu,
 * cân nặng, cảnh báo hay khoá huấn luyện.
 */
@Service
@RequiredArgsConstructor
public class TrainingSimulationService {

    /** Run không nhận lô nào quá thời gian này thì hết hạn, nhường chỗ cho run mới. */
    static final Duration ABANDON_AFTER = Duration.ofMinutes(2);

    private final TrainingSimulationRunRepository runs;
    private final TrainingSimulationPointRepository points;
    private final HorseRepository horses;
    private final UserRepository users;
    private final EntityManager em;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final TrainingLockService trainingLocks;

    // ---- ghi -----------------------------------------------------------------------------------------

    /** BE cấp runId và giữ khoá một người ghi; run ACTIVE còn sống của buổi → 409 SIMULATION_RUN_ACTIVE. */
    @Transactional
    public Run start(Long sessionId, AuthUser user) {
        TrainingSession session = lockSession(sessionId);
        requireWriter(session, user);
        LocalDateTime now = LocalDateTime.now(clock);
        requireWritableSession(session);
        Optional<TrainingSimulationRun> active = runs.findFirstBySession_IdAndActiveSessionIdIsNotNull(sessionId);
        if (active.isPresent()) {
            if (!isAbandoned(active.get(), now)) {
                throw ApiException.conflict("SIMULATION_RUN_ACTIVE",
                        "Buổi tập này đang có một lượt mô phỏng được ghi. Chỉ một tab được ghi tại một thời điểm.");
            }
            expire(active.get(), now);
            runs.flush();
        }
        TrainingSimulationRun run = runs.save(TrainingSimulationRun.builder().session(session)
                .runId(UUID.randomUUID()).writer(users.getReferenceById(user.id())).status(SimulationRunStatus.ACTIVE)
                .startedAt(now).activeSessionId(sessionId).build());
        return toRun(run);
    }

    /** Upsert theo (runId, elapsedMs): gửi lại cùng lô không tạo trùng, không xóa điểm cũ. */
    @Transactional
    public Run saveBatch(Long sessionId, SaveSimulationBatchRequest request, AuthUser user) {
        TrainingSession session = lockSession(sessionId);
        requireWriter(session, user);
        TrainingSimulationRun run = runs.findByRunId(request.runId()).filter(r -> r.getSession().getId().equals(sessionId))
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy lượt mô phỏng này của buổi tập."));
        if (!run.getWriter().getId().equals(user.id())) {
            throw ApiException.forbidden("Lượt mô phỏng này đang do người khác ghi.");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (run.getStatus() == SimulationRunStatus.CLOSED) {
            throw ApiException.conflict("SIMULATION_RUN_CLOSED", "Lượt mô phỏng đã đóng, không ghi thêm được.");
        }
        if (run.getStatus() == SimulationRunStatus.ACTIVE && isAbandoned(run, now)) {
            // Chính người ghi quay lại sau khi bỏ dở: coi như còn sống nếu không ai chiếm chỗ.
            run.setLastBatchAt(now);
        }
        if (run.getStatus() == SimulationRunStatus.EXPIRED) {
            if (runs.findFirstBySession_IdAndActiveSessionIdIsNotNull(sessionId).isPresent()) {
                throw ApiException.conflict("SIMULATION_RUN_EXPIRED",
                        "Lượt mô phỏng đã hết hạn và buổi tập đã có lượt khác. Hãy mở lại từ đầu.");
            }
            run.setStatus(SimulationRunStatus.ACTIVE);
            run.setActiveSessionId(sessionId);
        }
        requireWritableSession(session);

        Map<Long, SaveSimulationBatchRequest.Point> byElapsed = new LinkedHashMap<>();
        for (SaveSimulationBatchRequest.Point p : request.points()) byElapsed.put(p.elapsedMs(), p);
        Map<Long, TrainingSimulationPoint> existing = points.findByRun_IdAndElapsedMsIn(run.getId(), byElapsed.keySet())
                .stream().collect(Collectors.toMap(TrainingSimulationPoint::getElapsedMs, p -> p));
        List<TrainingSimulationPoint> toSave = new ArrayList<>();
        for (SaveSimulationBatchRequest.Point p : byElapsed.values()) {
            TrainingSimulationPoint row = existing.get(p.elapsedMs());
            if (row == null) row = TrainingSimulationPoint.builder().run(run).elapsedMs(p.elapsedMs()).build();
            row.setPayload(write(p.payload()));
            toSave.add(row);
        }
        points.saveAll(toSave);
        long max = byElapsed.keySet().stream().mapToLong(Long::longValue).max().orElse(0);
        run.setLastSavedElapsedMs(run.getLastSavedElapsedMs() == null ? max : Math.max(run.getLastSavedElapsedMs(), max));
        run.setLastBatchAt(now);
        return toRun(runs.save(run));
    }

    // ---- đọc -----------------------------------------------------------------------------------------

    /**
     * Không truyền runId: chưa có mô phỏng → hasData=false kèm thông báo, run ACTIVE được ưu tiên, sau đó là lượt mới nhất có điểm.
     * Có runId: trả đúng lượt đó của buổi (ACTIVE, EXPIRED hay CLOSED), không có hoặc thuộc buổi khác → 404.
     * Chỉ chuẩn hoá trạng thái như đọc thường, không mở lại lượt, không đổi người ghi.
     */
    @Transactional
    public Session getForSession(Long sessionId, UUID runId, AuthUser user) {
        TrainingSession session = find(sessionId);
        requireReader(session, user);
        List<TrainingSimulationRun> all = runs.findBySession_IdOrderByIdDesc(sessionId);
        LocalDateTime now = LocalDateTime.now(clock);
        for (TrainingSimulationRun r : all) {
            if (r.getStatus() == SimulationRunStatus.ACTIVE
                    && (session.getStatus() == SessionStatus.DONE || session.getStatus() == SessionStatus.CANCELED)) {
                close(r, now);
            } else if (r.getStatus() == SimulationRunStatus.ACTIVE && isAbandoned(r, now)) {
                expire(r, now);
            }
        }
        TrainingSimulationRun chosen;
        if (runId != null) {
            chosen = all.stream().filter(r -> r.getRunId().equals(runId)).findFirst()
                    .orElseThrow(() -> ApiException.notFound("Không tìm thấy lượt mô phỏng này của buổi tập."));
        } else {
            chosen = all.stream().filter(r -> r.getStatus() == SimulationRunStatus.ACTIVE).findFirst()
                    .or(() -> all.stream().filter(r -> r.getLastSavedElapsedMs() != null).findFirst())
                    .orElse(null);
        }
        if (chosen == null) {
            return new Session(sessionId, false, "Buổi tập này chưa có dữ liệu mô phỏng.", null, null, null, null, null, List.of());
        }
        List<Point> pts = points.findByRun_IdOrderByElapsedMsAsc(chosen.getId()).stream()
                .map(p -> new Point(p.getElapsedMs(), read(p.getPayload()))).toList();
        return new Session(sessionId, chosen.getLastSavedElapsedMs() != null, null, chosen.getRunId(), chosen.getStatus().name(), chosen.getWriter().getId(),
                chosen.getStartedAt(), chosen.getLastSavedElapsedMs(), pts);
    }

    /** Các lượt đã lưu của một ngựa, phân trang, mới nhất theo ngày buổi tập; lọc khoảng ngày tùy chọn. */
    @Transactional(readOnly = true)
    public Page<HorseItem> listForHorse(Long horseId, LocalDate from, LocalDate to, Pageable pageable, AuthUser user) {
        Horse horse = horses.findById(horseId).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        requireHorseReader(horse, user);
        return runs.findByHorse(horseId, from, to, pageable).map(r -> new HorseItem(r.getSession().getId(),
                r.getSession().getSessionDate(), r.getRunId(), r.getStatus().name(), r.getStartedAt(),
                r.getLastSavedElapsedMs(), points.countByRun_Id(r.getId())));
    }

    // ---- quyền và trạng thái -------------------------------------------------------------------------

    /** HLV phụ trách ngựa hoặc Groom được giao buổi này. */
    private void requireWriter(TrainingSession session, AuthUser user) {
        if (isAssignedGroom(session, user)) return;
        if (user.role() == RoleCode.GROOM) {
            throw ApiException.forbidden("Chỉ Groom được giao buổi tập hoặc Head Trainer phụ trách mới ghi được mô phỏng.");
        }
        TrainingAccess.requireResponsibleTrainer(session.getPlan().getHorse(), user);
    }

    /** HLV phụ trách, Quản lý, Bác sĩ được xem ngựa, và Groom được giao buổi (để người ghi tải lại trang). Chủ ngựa bị chặn. */
    private void requireReader(TrainingSession session, AuthUser user) {
        if (isAssignedGroom(session, user)) return;
        requireHorseReader(session.getPlan().getHorse(), user);
    }

    private void requireHorseReader(Horse horse, AuthUser user) {
        switch (user.role()) {
            case HEAD_TRAINER -> TrainingAccess.requireResponsibleTrainer(horse, user);
            case CLUB_MANAGER, VETERINARIAN -> TrainingAccess.checkCanView(horse, user);
            default -> throw ApiException.forbidden("Bạn không có quyền xem mô phỏng buổi tập.");
        }
    }

    private static boolean isAssignedGroom(TrainingSession session, AuthUser user) {
        return user.role() == RoleCode.GROOM && session.getGroom() != null && session.getGroom().getId().equals(user.id());
    }

    private void requireWritableSession(TrainingSession session) {
        if (trainingLocks.isLocked(session.getPlan().getHorse())) {
            throw ApiException.conflict("TRAINING_LOCKED", "Ngựa đang bị khoá huấn luyện, đã dừng ghi mô phỏng.");
        }
        if (session.getStatus() == SessionStatus.PLANNED) {
            throw ApiException.conflict("SESSION_NOT_STARTED",
                    "Buổi tập chưa được bắt đầu. Hãy bắt đầu buổi tập trước khi ghi mô phỏng.");
        }
        if (session.getStatus() != SessionStatus.IN_PROGRESS) {
            throw ApiException.conflict("SIMULATION_SESSION_CLOSED",
                    "Buổi tập đã kết thúc hoặc không còn hiệu lực, không ghi mô phỏng được nữa.");
        }
    }

    private static boolean isAbandoned(TrainingSimulationRun run, LocalDateTime now) {
        LocalDateTime last = run.getLastBatchAt() != null ? run.getLastBatchAt() : run.getStartedAt();
        return last.plus(ABANDON_AFTER).isBefore(now);
    }

    /** Cùng thứ tự với phát lại. Không có lượt mới được coi là buổi thủ công. */
    @Transactional(readOnly = true)
    public Integer savedDistanceForCompletion(Long sessionId, UUID runId) {
        var all = runs.findBySession_IdOrderByIdDesc(sessionId);
        if (runId != null && all.stream().noneMatch(r -> runId.equals(r.getRunId()))) {
            throw ApiException.notFound("Không tìm thấy lượt mô phỏng này của buổi tập.");
        }
        if (all.isEmpty()) return null;
        var current = all.stream().filter(r -> r.getStatus() == SimulationRunStatus.ACTIVE).findFirst()
                .or(() -> all.stream().filter(r -> r.getLastSavedElapsedMs() != null).findFirst())
                .orElse(all.getFirst());
        if (runId != null && !runId.equals(current.getRunId())) {
            throw ApiException.conflict("SIMULATION_RUN_CHANGED", "Lượt mô phỏng đã thay đổi. Hãy tải lại buổi tập.");
        }
        // FE lưu payload.distance theo mét. Không làm tròn lên khi còn thiếu một phần mét.
        return points.findFirstByRun_IdOrderByElapsedMsDesc(current.getId())
                .map(p -> read(p.getPayload())).map(p -> p.path("distance"))
                .filter(d -> d.isNumber() && d.canConvertToInt() && d.asDouble() >= 0)
                .map(JsonNode::intValue).orElse(0);
    }

    /** Số lượt mô phỏng đã có điểm của buổi tập. */
    @Transactional(readOnly = true)
    public int countRuns(Long sessionId) {
        return (int) runs.findBySession_IdOrderByIdDesc(sessionId).stream()
                .filter(r -> r.getLastSavedElapsedMs() != null).count();
    }

    /** Hoàn thành buổi tập thì đóng lượt đang ghi, không chờ lần đọc sau. */
    @Transactional
    public void closeActiveRun(Long sessionId) {
        runs.findFirstBySession_IdAndActiveSessionIdIsNotNull(sessionId)
                .ifPresent(r -> close(r, LocalDateTime.now(clock)));
    }

    private void expire(TrainingSimulationRun run, LocalDateTime now) {
        run.setStatus(SimulationRunStatus.EXPIRED);
        run.setActiveSessionId(null);
        run.setClosedAt(now);
        runs.save(run);
    }

    private void close(TrainingSimulationRun run, LocalDateTime now) {
        run.setStatus(SimulationRunStatus.CLOSED);
        run.setActiveSessionId(null);
        run.setClosedAt(now);
        runs.save(run);
    }

    // ---- hỗ trợ --------------------------------------------------------------------------------------

    private TrainingSession find(Long id) {
        TrainingSession s = em.find(TrainingSession.class, id);
        if (s == null) throw ApiException.notFound("Không tìm thấy buổi tập.");
        return s;
    }

    /** Khoá dòng buổi tập để hai yêu cầu bắt đầu cùng lúc chạy tuần tự. */
    private TrainingSession lockSession(Long id) {
        TrainingSession s = em.find(TrainingSession.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (s == null) throw ApiException.notFound("Không tìm thấy buổi tập.");
        return s;
    }

    private static Run toRun(TrainingSimulationRun r) {
        return new Run(r.getRunId(), r.getSession().getId(), r.getStatus().name(), r.getStartedAt(), r.getLastSavedElapsedMs());
    }

    private String write(JsonNode node) {
        try {
            return node == null || node.isNull() ? null : mapper.writeValueAsString(node);
        } catch (JsonProcessingException e) {
            throw ApiException.badRequest("Dữ liệu điểm mô phỏng không hợp lệ.");
        }
    }

    private JsonNode read(String text) {
        try {
            return text == null ? null : mapper.readTree(text);
        } catch (JsonProcessingException e) {
            return null;
        }
    }
}
