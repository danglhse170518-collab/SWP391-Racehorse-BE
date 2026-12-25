package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.CreateTrainingPlanRequest;
import com.rtms.dto.request.RestoreTrainingPlanRequest;
import com.rtms.dto.request.UpdateTrainingPlanRequest;
import com.rtms.dto.response.TrainingPlanResponse;
import com.rtms.dto.response.TrainingSessionResponse;
import com.rtms.dto.response.TrainingTemplateResponse;
import com.rtms.dto.response.UncoveredHorseResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingPlanTemplate;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.PlanStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.ServicePackage;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.entity.enums.TrainingPhase;
import com.rtms.exception.ApiException;
import com.rtms.repository.SessionCancelRequestRepository;
import com.rtms.repository.TrainingLockRepository;
import com.rtms.repository.TrainingPlanRepository;
import com.rtms.repository.TrainingPlanTemplateRepository;
import com.rtms.repository.TrainingSessionRepository;
import com.rtms.response.PageResponse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Flow 02: lập, xem và đóng giáo án huấn luyện từ giáo án mẫu của một giai đoạn (BR-12, BR-13, BR-14, BR-61). */
@Service
@RequiredArgsConstructor
public class TrainingPlanService {

    /** Giáo án phải phủ ít nhất số ngày này (tính cả ngày đầu và ngày cuối). */
    static final int MIN_PLAN_DAYS = 7;

    private final HorseService horseService;
    private final TrainingLockService lockService;
    private final HorseWeightService weightService;
    private final TrainingSettings settings;
    private final TrainingPlanTemplateRepository templates;
    private final TrainingPlanRepository plans;
    private final TrainingSessionRepository sessions;
    private final SessionCancelRequestRepository cancellations;
    private final TrainingLockRepository locks;
    private final EntityManager entityManager;
    private final TrainingSessionPresenter presenter;
    private final TrainingShiftService shifts;
    private final java.time.Clock clock;
    private final PackageSettings packageSettings;

    /** Ngựa Đủ điều kiện nhưng chưa có giáo án, kèm ngày giáo án gần nhất kết thúc (null nếu chưa từng có). */
    public record Gap(Horse horse, LocalDate lastCovered) {
    }

    @Transactional(readOnly = true)
    public List<TrainingTemplateResponse> listTemplates() {
        return listTemplates(null);
    }

    /** {@code editable} = true khi người xem là Head Trainer. */
    @Transactional(readOnly = true)
    public List<TrainingTemplateResponse> listTemplates(com.rtms.config.security.AuthUser actor) {
        return listTemplates(actor, null);
    }

    /** Lọc theo gói khi {@code servicePackage} có giá trị (mẫu chưa có gói không nằm trong kết quả lọc). */
    @Transactional(readOnly = true)
    public List<TrainingTemplateResponse> listTemplates(com.rtms.config.security.AuthUser actor,
                                                        com.rtms.entity.enums.ServicePackage servicePackage) {
        boolean editable = actor != null && actor.role() == com.rtms.entity.enums.RoleCode.HEAD_TRAINER;
        List<TrainingPlanTemplate> found = servicePackage == null ? templates.findByActiveTrueOrderByIdAsc()
                : templates.findByActiveTrueAndServicePackageOrderByIdAsc(servicePackage);
        return found.stream().map(t -> TrainingTemplateResponse.from(t, editable)).toList();
    }

    // ---- lập giáo án ---------------------------------------------------------------------------------

    @Transactional
    public TrainingPlanResponse create(CreateTrainingPlanRequest request, AuthUser user) {
        Horse horse = horseService.getById(request.horseId());
        entityManager.flush();
        entityManager.refresh(horse, LockModeType.PESSIMISTIC_WRITE);
        TrainingAccess.requireResponsibleTrainer(horse, user);

        TrainingPlanTemplate template = templates.findById(request.templateId()).filter(TrainingPlanTemplate::isActive)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy giáo án mẫu."));
        checkNewDates(request.startDate(), request.endDate());
        checkInitialPackagePaid(horse);
        checkHorseCanTrain(horse);
        checkTemplatePackage(horse, template);
        if (!template.isRecovery()) requireRecoveryPlanSinceUnlock(horse);
        TrainingPlan plan = TrainingPlan.builder().horse(horse).trainer(horse.getTrainer()).template(template)
                .phase(template.getPhase()).startDate(request.startDate()).endDate(request.endDate())
                .goal(request.goal() == null || request.goal().isBlank() ? null : request.goal().trim())
                .status(PlanStatus.ACTIVE).build();
        plan.copyParametersFrom(template, false);
        applyOverrides(plan, request);
        checkPackageLimits(horse, plan.getSessionsPerWeek(), plan.getMinDistanceM(), plan.getMaxDistanceM(),
                plan.getLightPct(), plan.getMediumPct(), plan.getHeavyPct());
        checkPlanAge(horse, plan, request.startDate(), plan.getHeavyPct());
        if (plans.existsActiveOverlapping(horse.getId(), request.startDate(), request.endDate())) {
            throw ApiException.conflict("Ngựa đã có giáo án đang áp dụng trùng thời gian này.");
        }

        plan = plans.save(plan);

        List<String> notes = new ArrayList<>();
        if (horse.getHealthStatus() == HealthStatus.MONITORING) {
            notes.add("Ngựa đang ở trạng thái Theo dõi: chỉ được xếp buổi tập Nhẹ.");
        }
        HorseWeightService.Reading weight = weightService.summary(horse).current();
        if (weight != null) {
            notes.add("Cân nặng hiện tại: " + weight.weightKg().stripTrailingZeros().toPlainString() + " kg"
                    + (weight.date() == null ? "" : " (ngày " + TrainingAccess.date(weight.date()) + ")") + ".");
        }
        return TrainingPlanResponse.from(plan, notes, List.of());
    }

    private void checkNewDates(LocalDate start, LocalDate end) {
        if (end.isBefore(start)) {
            throw ApiException.badRequest("Ngày kết thúc phải bằng hoặc sau ngày bắt đầu.");
        }
        if (start.isBefore(LocalDate.now(clock))) {
            throw ApiException.badRequest("Ngày bắt đầu giáo án không được trước hôm nay.");
        }
        if (ChronoUnit.DAYS.between(start, end) + 1 < MIN_PLAN_DAYS) {
            throw ApiException.badRequest("Giáo án phải kéo dài tối thiểu " + MIN_PLAN_DAYS
                    + " ngày (tính cả ngày bắt đầu và ngày kết thúc).");
        }
    }

    /** Chỉ lập giáo án mới cho ngựa đã thanh toán gói tháng đầu của đợt nhập chuồng hiện tại. */
    private void checkInitialPackagePaid(Horse horse) {
        if (!horse.isInitialPackagePaid()) {
            throw ApiException.conflict("INITIAL_PACKAGE_PAYMENT_REQUIRED", "Ngựa " + horse.getName()
                    + " chưa thanh toán gói tháng đầu nên chưa thể lập giáo án mới.");
        }
    }

    /** BR-13, BR-14: ngựa phải đang ở trung tâm, không Chấn thương/Cách ly và không bị khoá huấn luyện. */
    private void checkHorseCanTrain(Horse horse) {
        if (horse.getLifeStatus() != LifeStatus.ACTIVE) {
            throw ApiException.badRequest("Ngựa không ở trung tâm huấn luyện nên không thể lập giáo án.");
        }
        HealthStatus health = horse.getHealthStatus();
        if (health == HealthStatus.INJURED || health == HealthStatus.QUARANTINE) {
            throw ApiException.badRequest("Ngựa đang ở trạng thái " + health.label()
                    + " nên không thể lập giáo án mới.");
        }
        if (lockService.isLocked(horse)) {
            throw ApiException.badRequest("Ngựa đang bị khoá huấn luyện nên không thể lập giáo án mới.");
        }
    }

    /**
     * Mẫu phải có gói; ngựa Cơ bản chỉ dùng mẫu Cơ bản, ngựa Nâng cao dùng cả hai. Ngựa chưa ghi gói được coi là
     * Nâng cao ({@link Horse#effectivePackage()}).
     */
    private static void checkTemplatePackage(Horse horse, TrainingPlanTemplate template) {
        if (template.getServicePackage() == null) {
            throw ApiException.conflict("TEMPLATE_PACKAGE_REQUIRED", "Giáo án mẫu \"" + template.getName()
                    + "\" chưa chọn gói dịch vụ. Vui lòng chọn gói cho mẫu trước khi áp dụng.");
        }
        if (horse.effectivePackage() == ServicePackage.BASIC && template.getServicePackage() != ServicePackage.BASIC) {
            throw ApiException.badRequest("Giáo án mẫu \"" + template.getName() + "\" thuộc "
                    + template.getServicePackage().label() + ", không áp dụng cho ngựa " + ServicePackage.BASIC.label() + ".");
        }
    }

    /** Giới hạn của gói thực tế của ngựa cho bộ thông số của giáo án (tạo, ghi đè, sửa). */
    private void checkPackageLimits(Horse horse, Integer sessionsPerWeek, Integer minDistance, Integer maxDistance,
                                    Integer light, Integer medium, Integer heavy) {
        PackageTrainingRules.validate(horse.effectivePackage(), sessionsPerWeek, minDistance, maxDistance, light,
                medium, heavy, packageSettings.basicMaxSessionsPerWeek());
    }

    /** BR-61: giáo án đầu tiên sau khi gỡ khoá phải dùng mẫu hồi phục. */
    private void requireRecoveryPlanSinceUnlock(Horse horse) {
        LocalDateTime lifted = lockService.lastLiftedAt(horse.getId()).orElse(null);
        if (lifted == null) return;
        boolean planSinceLift = plans.findFirstByHorse_IdAndStatusNotOrderByCreatedAtDescIdDesc(horse.getId(), PlanStatus.DELETED)
                .map(p -> p.getCreatedAt() != null && !p.getCreatedAt().isBefore(lifted)
                        && !lifted.equals(p.getClosedAt())).orElse(false);
        if (!planSinceLift) {
            throw ApiException.badRequest("Ngựa vừa được gỡ khoá huấn luyện nên giáo án kế tiếp phải bắt đầu "
                    + "bằng mẫu Hồi phục.");
        }
    }

    private void checkPlanAge(Horse horse, TrainingPlan plan, LocalDate start, Integer heavyPct) {
        if (horse.getBirthDate() == null) return;
        int heavyAge = settings.minAgeHeavyYears();
        if (heavyPct != null && heavyPct > 0
                && Period.between(horse.getBirthDate(), start).getYears() < heavyAge) {
            throw ApiException.badRequest("HEAVY_PLAN_UNDER_AGE", "Ngựa dưới " + heavyAge
                    + " tuổi không áp dụng được giáo án có buổi Nặng. Hãy chọn mẫu không có buổi Nặng.");
        }
        if (plan.getMinAgeYears() == null) return;
        if (Period.between(horse.getBirthDate(), start).getYears() < plan.getMinAgeYears()) {
            String source = plan.getTemplate() != null ? plan.getTemplate().getName() : plan.getName();
            throw ApiException.badRequest("Ngựa chưa đủ " + plan.getMinAgeYears() + " tuổi cho giáo án mẫu "
                    + source + ".");
        }
    }

    /** Ghi đè các thông số mà request có gửi (null = giữ giá trị chép từ mẫu), rồi kiểm tra lại tính hợp lệ. */
    private static void applyOverrides(TrainingPlan plan, CreateTrainingPlanRequest r) {
        if (r.name() != null && !r.name().isBlank()) plan.setName(r.name().trim());
        if (r.minAgeYears() != null) plan.setMinAgeYears(r.minAgeYears());
        if (r.sessionsPerWeek() != null) plan.setSessionsPerWeek(r.sessionsPerWeek());
        if (r.minDistanceM() != null) plan.setMinDistanceM(r.minDistanceM());
        if (r.maxDistanceM() != null) plan.setMaxDistanceM(r.maxDistanceM());
        if (r.lightPct() != null) plan.setLightPct(r.lightPct());
        if (r.mediumPct() != null) plan.setMediumPct(r.mediumPct());
        if (r.heavyPct() != null) plan.setHeavyPct(r.heavyPct());
        boolean overridden = r.name() != null || r.minAgeYears() != null || r.sessionsPerWeek() != null
                || r.minDistanceM() != null || r.maxDistanceM() != null || r.lightPct() != null
                || r.mediumPct() != null || r.heavyPct() != null;
        if (overridden) plan.setCustomized(true);
    }

    // ---- sửa giáo án ---------------------------------------------------------------------------------

    /**
     * Head Trainer phụ trách sửa giáo án đang áp dụng. Không đổi ngựa, mẫu nguồn, ngày bắt đầu, giai đoạn, tuổi
     * (nên quy tắc Hồi phục sau khoá giữ nguyên). Ngày kết thúc mới làm buổi chưa huỷ nằm ngoài khoảng thì 409
     * PLAN_SESSIONS_OUT_OF_RANGE và không lưu gì; chỉ lệch thông số thì lưu, các buổi giữ nguyên.
     */
    @Transactional
    public TrainingPlanResponse update(Long id, UpdateTrainingPlanRequest r, AuthUser user) {
        TrainingPlan plan = lockForTrainer(id, user);
        if (lockService.isLocked(plan.getHorse())) {
            throw ApiException.conflict("Ngựa đang bị khoá huấn luyện, không thể sửa giáo án.");
        }
        LocalDate today = LocalDate.now(clock);
        if (plan.getStatus() != PlanStatus.ACTIVE) {
            throw ApiException.badRequest("Giáo án đã đóng, không thể sửa.");
        }
        if (plan.getEndDate().isBefore(today)) {
            throw ApiException.badRequest("Giáo án đã quá ngày kết thúc, không thể sửa.");
        }
        if (!r.version().equals(plan.getVersion())) throw versionConflict();

        if (r.endDate().isBefore(plan.getStartDate())) {
            throw ApiException.badRequest("Ngày kết thúc phải bằng hoặc sau ngày bắt đầu.");
        }
        if (ChronoUnit.DAYS.between(plan.getStartDate(), r.endDate()) + 1 < MIN_PLAN_DAYS) {
            throw ApiException.badRequest("Giáo án phải kéo dài tối thiểu " + MIN_PLAN_DAYS
                    + " ngày (tính cả ngày bắt đầu và ngày kết thúc).");
        }
        checkPackageLimits(plan.getHorse(), r.sessionsPerWeek(), r.minDistanceM(), r.maxDistanceM(), r.lightPct(),
                r.mediumPct(), r.heavyPct());
        checkPlanAge(plan.getHorse(), plan, plan.getStartDate(), r.heavyPct());
        if (plans.existsActiveOverlappingExcluding(plan.getHorse().getId(), plan.getStartDate(), r.endDate(), plan.getId())) {
            throw ApiException.conflict("Ngựa đã có giáo án đang áp dụng trùng thời gian này.");
        }

        List<Map<String, Object>> outside = sessions.findByPlan_IdOrderBySessionDateAscStartTimeAscIdAsc(plan.getId())
                .stream().filter(s -> s.getStatus() != SessionStatus.CANCELED)
                // Buổi đã kết thúc trước đợt khôi phục chỉ thuộc lịch sử.
                .filter(s -> !s.getSessionDate().isBefore(plan.getStartDate())
                        || (s.getStatus() != SessionStatus.DONE && s.getStatus() != SessionStatus.MISSED))
                .filter(s -> s.getSessionDate().isBefore(plan.getStartDate()) || s.getSessionDate().isAfter(r.endDate()))
                .map(s -> {
                    Map<String, Object> m = new java.util.LinkedHashMap<>();
                    m.put("sessionId", s.getId());
                    m.put("date", s.getSessionDate());
                    m.put("shift", TrainingShiftService.shiftOf(s));
                    m.put("reason", s.getSessionDate().isAfter(r.endDate())
                            ? "Buổi tập nằm sau ngày kết thúc mới (" + TrainingAccess.date(r.endDate()) + ")."
                            : "Buổi tập nằm trước ngày bắt đầu giáo án.");
                    return m;
                }).toList();
        if (!outside.isEmpty()) {
            throw ApiException.conflict("PLAN_SESSIONS_OUT_OF_RANGE", "Có " + outside.size()
                    + " buổi tập nằm ngoài thời gian mới của giáo án. Hãy huỷ hoặc dời các buổi này trước.", outside);
        }

        plan.setName(r.name().trim());
        plan.setGoal(r.goal() == null || r.goal().isBlank() ? null : r.goal().trim());
        plan.setEndDate(r.endDate());
        plan.setSessionsPerWeek(r.sessionsPerWeek());
        plan.setMinDistanceM(r.minDistanceM());
        plan.setMaxDistanceM(r.maxDistanceM());
        plan.setLightPct(r.lightPct());
        plan.setMediumPct(r.mediumPct());
        plan.setHeavyPct(r.heavyPct());
        plan.setCustomized(true);
        try {
            plans.saveAndFlush(plan);
        } catch (org.springframework.orm.ObjectOptimisticLockingFailureException e) {
            throw versionConflict();
        }
        List<TrainingSessionResponse> list = presenter.many(
                sessions.findByPlan_IdOrderBySessionDateAscStartTimeAscIdAsc(id), user);
        return TrainingPlanResponse.from(plan, List.of(), list);
    }

    private static ApiException versionConflict() {
        return ApiException.conflict("PLAN_VERSION_CONFLICT",
                "Giáo án vừa được người khác cập nhật. Vui lòng tải lại.");
    }

    // ---- xem ----------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public PageResponse<TrainingPlanResponse> list(Long horseId, Long trainerId, TrainingPhase phase, PlanStatus status,
                                                   int page, int size, AuthUser user) {
        if (user.role() == RoleCode.HORSE_OWNER) {
            if (horseId == null) throw ApiException.badRequest("Vui lòng chọn ngựa của bạn để xem giáo án.");
            TrainingAccess.checkCanView(horseService.getById(horseId), user);
        }
        var result = plans.search(horseId, trainerId, phase, status, PageRequest.of(Math.max(page, 0),
                Math.min(Math.max(size, 1), 100)), LocalDate.now(clock));
        return PageResponse.of(result, TrainingPlanResponse::summary);
    }

    @Transactional(readOnly = true)
    public TrainingPlanResponse get(Long id, AuthUser user) {
        TrainingPlan plan = find(id);
        TrainingAccess.checkCanView(plan.getHorse(), user);
        List<TrainingSessionResponse> list = presenter.many(
                sessions.findByPlan_IdOrderBySessionDateAscStartTimeAscIdAsc(id), user);
        return TrainingPlanResponse.from(plan, List.of(), list);
    }

    /** Gỡ khóa kết thúc cả giáo án hiện tại lẫn giáo án đã lên trước cho giai đoạn tiếp theo. */
    void closeBeforeRecovery(Long horseId, LocalDateTime liftedAt) {
        for (var plan : plans.findByHorse_IdAndStatus(horseId, PlanStatus.ACTIVE)) {
            plan.setStatus(PlanStatus.CLOSED);
            plan.setClosedAt(liftedAt);
        }
    }

    /** Ngựa chưa có giáo án đang áp dụng; Head Trainer chỉ thấy ngựa mình phụ trách. */
    @Transactional(readOnly = true)
    public List<UncoveredHorseResponse> uncoveredHorses(AuthUser user) {
        return horsesWithoutPlan(LocalDate.now(clock)).stream()
                .filter(g -> user.role() != RoleCode.HEAD_TRAINER
                        || g.horse().getTrainer() != null && g.horse().getTrainer().getId().equals(user.id()))
                .sorted(Comparator.comparing(Gap::lastCovered, Comparator.nullsFirst(Comparator.naturalOrder())))
                .map(g -> UncoveredHorseResponse.of(g.horse(), g.lastCovered())).toList();
    }

    private TrainingPlan lockForTrainer(Long id, AuthUser user) {
        TrainingPlan plan = findForUpdate(id);
        entityManager.flush();
        entityManager.refresh(plan.getHorse(), LockModeType.PESSIMISTIC_WRITE);
        TrainingAccess.requireResponsibleTrainer(plan.getHorse(), user);
        return plan;
    }

    @Transactional
    public TrainingPlanResponse restore(Long id, RestoreTrainingPlanRequest request, AuthUser user) {
        TrainingPlan plan = lockForTrainer(id, user);
        if (plan.getStatus() != PlanStatus.CLOSED) {
            throw ApiException.conflict("Chỉ khôi phục được giáo án đã đóng.");
        }
        if (!plan.getVersion().equals(request.version())) throw versionConflict();
        checkNewDates(request.startDate(), request.endDate());
        if (request.startDate().equals(plan.getStartDate()) && request.endDate().equals(plan.getEndDate())) {
            throw ApiException.badRequest("Vui lòng thay đổi thời gian áp dụng khi khôi phục giáo án.");
        }
        Horse horse = plan.getHorse();
        checkInitialPackagePaid(horse);
        checkHorseCanTrain(horse);
        if (plan.getTemplate() != null) checkTemplatePackage(horse, plan.getTemplate());
        // Sau gỡ khóa phải lập giáo án Hồi phục mới trước khi dùng lại giáo án cũ.
        requireRecoveryPlanSinceUnlock(horse);
        PlanTargets targets = PlanTargets.of(plan);
        checkPackageLimits(horse, targets.sessionsPerWeek(), targets.minDistanceM(), targets.maxDistanceM(),
                targets.lightPct(), targets.mediumPct(), targets.heavyPct());
        checkPlanAge(horse, plan, request.startDate(), targets.heavyPct());
        if (plans.existsActiveOverlapping(horse.getId(), request.startDate(), request.endDate())) {
            throw ApiException.conflict("Ngựa đã có giáo án đang áp dụng trùng thời gian này.");
        }

        finishOldSchedule(id, user);
        plan.setStartDate(request.startDate());
        plan.setEndDate(request.endDate());
        plan.setTrainer(horse.getTrainer());
        plan.setClosedAt(null);
        plan.setStatus(PlanStatus.ACTIVE);
        plans.saveAndFlush(plan);
        return get(id, user);
    }

    @Transactional
    public void delete(Long id, AuthUser user) {
        TrainingPlan plan = lockForTrainer(id, user);
        if (!sessions.existsByPlan_Id(id)) {
            plans.delete(plan);
            return;
        }
        if (plan.getStatus() != PlanStatus.CLOSED) {
            throw ApiException.conflict("Giáo án đã có buổi tập. Hãy đóng giáo án trước khi xóa.");
        }
        finishOldSchedule(id, user);
        // Giữ khóa ngoại của buổi tập, phiếu sinh hiệu và đánh giá.
        plan.setStatus(PlanStatus.DELETED);
    }

    private void finishOldSchedule(Long id, AuthUser user) {
        var remaining = sessions.findByPlan_IdAndStatusInOrderByIdAsc(id,
                List.of(SessionStatus.PLANNED, SessionStatus.BLOCKED, SessionStatus.IN_PROGRESS));
        if (remaining.stream().anyMatch(s -> s.getStatus() == SessionStatus.IN_PROGRESS)) {
            throw ApiException.conflict("Cần kết thúc hoặc hủy buổi đang tập trước khi xóa hoặc khôi phục giáo án.");
        }
        cancelRemaining(remaining, user);
    }

    // ---- đóng giáo án --------------------------------------------------------------------------------

    @Transactional
    public TrainingPlanResponse close(Long id, AuthUser user) {
        TrainingPlan plan = findForUpdate(id);
        entityManager.flush();
        entityManager.refresh(plan.getHorse(), LockModeType.PESSIMISTIC_WRITE);
        TrainingAccess.requireTrainerOrManager(plan.getHorse(), user);
        if (plan.getStatus() != PlanStatus.ACTIVE) {
            throw ApiException.badRequest("Giáo án này đã đóng.");
        }
        plan.setStatus(PlanStatus.CLOSED);
        plan.setClosedAt(LocalDateTime.now(clock));
        cancelRemaining(sessions.findPlannedAfter(plan.getId(), LocalDate.now(clock)), user);
        plans.flush();
        return TrainingPlanResponse.from(plan, List.of(), List.of());
    }

    private void cancelRemaining(List<TrainingSession> canceled, AuthUser user) {
        if (canceled.isEmpty()) return;
        var actor = entityManager.getReference(com.rtms.entity.User.class, user.id());
        for (TrainingSession s : canceled) {
            s.setStatus(SessionStatus.CANCELED);
            s.setCancelReason("Giáo án đã đóng.");
            s.setCanceledBy(actor);
            s.setCanceledAt(LocalDateTime.now(clock));
        }
        cancellations.expirePending(canceled.stream().map(TrainingSession::getId).toList(), LocalDateTime.now(clock));
        canceled.forEach(s -> shifts.releaseIfEmpty(s.getSessionDate(), TrainingShiftService.shiftOf(s)));
    }

    // ---- dùng chung với job kiểm tra độ phủ giáo án ---------------------------------------------------

    /**
     * Ngựa đang ở trung tâm, Đủ điều kiện, không bị khoá và chưa có giáo án phủ ngày {@code day} (BR-60).
     * Ngựa Chấn thương, Cách ly, Theo dõi hoặc bị khoá không bị tính là thiếu giáo án.
     */
    @Transactional(readOnly = true)
    public List<Gap> horsesWithoutPlan(LocalDate day) {
        Set<Long> covered = new HashSet<>(plans.horseIdsCoveredOn(day));
        Set<Long> locked = new HashSet<>(locks.openLockedHorseIds());
        List<Horse> candidates = horseService.activeInStalls().stream()
                .filter(h -> h.getHealthStatus() == HealthStatus.ELIGIBLE && !h.isTrainingLocked() && h.isInitialPackagePaid())
                .filter(h -> !covered.contains(h.getId()) && !locked.contains(h.getId())).toList();
        if (candidates.isEmpty()) return List.of();

        Map<Long, LocalDate> lastEnd = new HashMap<>();
        for (TrainingPlan p : plans.findByHorse_IdIn(candidates.stream().map(Horse::getId).toList())) {
            LocalDate end = p.getClosedAt() != null && p.getClosedAt().toLocalDate().isBefore(p.getEndDate())
                    ? p.getClosedAt().toLocalDate() : p.getEndDate();
            lastEnd.merge(p.getHorse().getId(), end, (a, b) -> a.isAfter(b) ? a : b);
        }
        return candidates.stream().map(h -> new Gap(h, lastEnd.get(h.getId()))).toList();
    }

    /** Giáo án đang áp dụng kết thúc đúng ngày {@code endDate} (nhắc gia hạn). */
    @Transactional(readOnly = true)
    public List<TrainingPlan> activePlansEndingOn(LocalDate endDate) {
        return plans.findByStatusAndEndDate(PlanStatus.ACTIVE, endDate);
    }

    TrainingPlan find(Long id) {
        return plans.findById(id).filter(p -> p.getStatus() != PlanStatus.DELETED).orElseThrow(() -> ApiException.notFound("Không tìm thấy giáo án."));
    }

    /** Giáo án theo id, khoá dòng để thêm/dời buổi tập an toàn khi nhiều request cùng lúc. */
    TrainingPlan findForUpdate(Long id) {
        return plans.findByIdForUpdate(id).filter(p -> p.getStatus() != PlanStatus.DELETED).orElseThrow(() -> ApiException.notFound("Không tìm thấy giáo án."));
    }
}
