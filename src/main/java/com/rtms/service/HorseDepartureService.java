package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.RecordDepartureRequest;
import com.rtms.dto.response.HorseDepartureResponse;
import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;

/**
 * Ngựa rời trung tâm (BR-10): Club Manager ghi ngày và loại (nghỉ, bán, chủ rút, chết). Hệ thống giải phóng ô chuồng,
 * huỷ buổi tập, việc chăm sóc và lượt đăng ký đua sắp tới, đóng giáo án, khẩu phần và lịch chăm sóc phòng ngừa.
 * Lịch sử vẫn giữ để chủ ngựa xem; ngựa đã rời không thể hoạt động lại (quay lại phải làm hồ sơ nhập chuồng mới).
 * Ngừng tính phí từ ngày rời và hoá đơn cuối thuộc Flow 06 (dựa vào horses.departed_at).
 */
@Service
@RequiredArgsConstructor
public class HorseDepartureService {

    private final HorseRepository horseRepository;
    private final UserRepository userRepository;
    private final StallAssignmentRepository assignmentRepository;
    private final TrainingSessionRepository sessionRepository;
    private final TrainingPlanRepository planRepository;
    private final DietPlanRepository dietPlanRepository;
    private final PreventiveCareRepository preventiveCareRepository;
    private final CareTaskRepository careTaskRepository;
    private final RaceEntryService raceEntryService;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;
    private final GroomAssignmentService groomAssignments;
    private final HorseWithdrawalService withdrawals;
    private final Clock clock;

    @Transactional
    public HorseDepartureResponse depart(Long horseId, RecordDepartureRequest req, AuthUser actor) {
        return depart(horseId, req, userRepository.findById(actor.id()).orElseThrow());
    }

    /** Hệ thống tự ghi ngựa rời trung tâm (ví dụ quá hạn thanh toán tháng đầu); người ghi là một Club Manager đang hoạt động. */
    @Transactional
    public HorseDepartureResponse departBySystem(Long horseId, DepartureType type, String note) {
        User manager = userRepository.findByRole_CodeAndActiveTrue(RoleCode.CLUB_MANAGER).stream().findFirst().orElse(null);
        return depart(horseId, new RecordDepartureRequest(type, LocalDate.now(clock), note), manager);
    }

    private HorseDepartureResponse depart(Long horseId, RecordDepartureRequest req, User manager) {
        Horse horse = horseRepository.findForUpdate(horseId).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        if (horse.getLifeStatus() != LifeStatus.ACTIVE) {
            throw ApiException.conflict("Chỉ ghi rời trung tâm cho ngựa đang ở trung tâm (hiện: "
                    + (horse.getLifeStatus() == null ? "chưa rõ" : horse.getLifeStatus().label()) + ").");
        }
        LocalDate day = req.departureDate();
        if (day.isAfter(LocalDate.now(clock))) throw ApiException.badRequest("Ngày rời không được ở tương lai.");
        if (horse.getAdmittedAt() != null && day.isBefore(horse.getAdmittedAt())) {
            throw ApiException.badRequest("Ngày rời không được trước ngày nhập chuồng (" + CareAccess.date(horse.getAdmittedAt()) + ").");
        }
        String reason = "Ngựa rời trung tâm (" + req.type().label() + ").";
        LocalDateTime now = LocalDateTime.now(clock);
        withdrawals.onDeparture(horse, req.type(), day, now);

        // Ô chuồng
        Stall stall = horse.getStall();
        String stallCode = stall == null ? null : stall.getCode();
        User groom = stall == null ? null : GroomAssignmentService.currentGroom(horse, LocalDate.now(clock));
        groomAssignments.endAllForHorse(horse, day);
        for (StallAssignment a : assignmentRepository.findByHorse_IdAndMovedOutAtIsNull(horseId)) a.setMovedOutAt(now);
        if (stall != null) {
            stall.setStatus(StallStatus.AVAILABLE);
            horse.setStall(null);
        }

        // Huấn luyện
        int sessions = 0;
        for (TrainingSession s : sessionRepository.findByPlan_Horse_IdAndStatus(horseId, SessionStatus.PLANNED)) {
            if (s.getSessionDate().isBefore(day)) continue;
            s.setStatus(SessionStatus.CANCELED);
            s.setCancelReason(reason);
            sessions++;
        }
        List<TrainingPlan> plans = planRepository.findByHorse_IdAndStatus(horseId, PlanStatus.ACTIVE);
        plans.forEach(p -> { p.setStatus(PlanStatus.CLOSED); p.setClosedAt(now); });

        // Dinh dưỡng, chăm sóc, phòng ngừa
        List<DietPlan> diets = dietPlanRepository.findByHorse_IdAndStatusIn(horseId,
                EnumSet.of(DietPlanStatus.PROPOSED, DietPlanStatus.RETURNED, DietPlanStatus.APPROVED, DietPlanStatus.ACTIVE));
        diets.forEach(d -> d.setStatus(DietPlanStatus.CLOSED));
        List<PreventiveCare> preventive = preventiveCareRepository.calendar(horseId, PreventiveCare.Status.SCHEDULED);
        preventive.forEach(p -> p.setStatus(PreventiveCare.Status.CANCELED));
        List<CareTask> tasks = careTaskRepository.findByHorse_IdAndStatusAndTaskDateGreaterThanEqual(horseId,
                CareTaskStatus.PENDING, day);
        careTaskRepository.deleteAll(tasks);

        // Đua
        int entries = raceEntryService.cancelForHorse(horse, reason);

        horse.setLifeStatus(LifeStatus.valueOf(req.type().name()));
        horse.setDepartedAt(day);
        horse.setDepartureType(req.type());
        horse.setDepartureNote(req.note() == null || req.note().isBlank() ? null : req.note().trim());

        String summary = "Ngựa " + horse.getName() + " (" + horse.getCode() + ") rời trung tâm ngày " + CareAccess.date(day)
                + ": " + req.type().label() + ".";
        auditLogService.log(manager, "HORSE_DEPARTURE", "horses", horseId, summary
                + " Huỷ " + sessions + " buổi tập, " + tasks.size() + " việc chăm sóc, " + entries + " lượt đua; đóng "
                + plans.size() + " giáo án, " + diets.size() + " khẩu phần, " + preventive.size() + " lịch phòng ngừa.");
        String link = "/horses/" + horseId;
        if (horse.getOwner() != null) notificationService.notify(horse.getOwner(), "Ngựa đã rời trung tâm", summary, link);
        for (User u : new User[]{horse.getTrainer(), horse.getVet(), groom}) {
            if (u != null && u.isActive()) notificationService.notify(u, "Ngựa đã rời trung tâm", summary, link);
        }
        return new HorseDepartureResponse(horseId, horse.getName(), horse.getLifeStatus().name(), req.type().name(), day,
                stallCode, sessions, plans.size(), diets.size(), preventive.size(), tasks.size(), entries);
    }
}
