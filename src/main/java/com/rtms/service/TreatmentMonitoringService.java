package com.rtms.service;

import com.rtms.dto.request.TreatmentExamRequest.Monitoring;
import com.rtms.entity.*;
import com.rtms.entity.TreatmentMonitoringPlan.Mode;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.List;

@Service
@RequiredArgsConstructor
public class TreatmentMonitoringService {
    private final TreatmentMonitoringPlanRepository plans;
    private final MedicalRecordRepository records;
    private final HorseRepository horses;
    private final TrainingLockService locks;
    private final Clock clock;
    private final NotificationRepository notifications;
    private final NotificationService messages;

    @org.springframework.scheduling.annotation.Scheduled(cron = "0 0 * * * *", zone = "Asia/Ho_Chi_Minh")
    @Transactional
    public void remind() {
        for (var horse : horses.findTreatmentQueue(null, java.util.EnumSet.of(HealthStatus.MONITORING,
                HealthStatus.INJURED, HealthStatus.QUARANTINE), org.springframework.data.domain.Pageable.unpaged())) {
            var owner = horse.getVet();
            if (owner == null || !owner.isActive()) continue;
            var exam = latest(horse.getId());
            var view = describe(horse, exam, plan(exam));
            String title = switch (view.status()) {
                case "REVIEW_REQUIRED" -> "Hết thời gian theo dõi, cần đánh giá";
                case "OVERDUE" -> "Quá hạn tái khám";
                case "WAITING_UNLOCK" -> "Chờ xem xét mở khóa tập luyện";
                default -> null;
            };
            if (title == null) continue;
            var link = "/vet/horses/" + horse.getId() + "/treatment?record=" + view.recordId() + "&state=" + view.status();
            if (!notifications.existsByUser_IdAndLink(owner.getId(), link)) {
                messages.notify(owner, title, "Ngựa " + horse.getName() + ". Vui lòng kiểm tra hồ sơ điều trị.", link);
            }
        }
    }

    public record View(Long recordId, Mode mode, LocalDate startDate, LocalDate endDate,
                       Integer intervalDays, ShiftType shiftType, String stage, String note,
                       LocalDate followUpDate, String status, boolean hasPlan, LocalDate nextCheckDate) {}

    MedicalRecord latest(Long id) {
        var latest = records.findFirstByHorse_IdAndExamTypeInOrderByExamDateDescIdDesc(id,
                List.of(ExamType.INCIDENT, ExamType.FOLLOW_UP)).orElse(null);
        // Khóa khẩn cấp tạo bản ghi kỹ thuật, không thay thế chỉ định của lần khám trước.
        if (latest != null && latest.getExamType() == ExamType.INCIDENT && latest.getIncidentId() == null
                && Boolean.FALSE.equals(latest.getFitForTraining()) && latest.getFollowUpDate() == null) {
            return records.outstandingAppointment(id, latest.getId()).orElse(latest);
        }
        return latest;
    }

    TreatmentMonitoringPlan plan(MedicalRecord exam) {
        return exam == null ? null : plans.findByRecord_Id(exam.getId()).orElse(null);
    }

    @Transactional(readOnly = true)
    public View current(Long horseId) {
        Horse horse = horses.findById(horseId).filter(h -> !h.isDeleted())
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        var exam = latest(horseId);
        return describe(horse, exam, plan(exam));
    }

    View describe(Horse horse, MedicalRecord exam, TreatmentMonitoringPlan p) {
        var today = LocalDate.now(clock);
        var date = exam == null ? null : exam.getFollowUpDate();
        boolean tracking = HorseTreatmentService.needsFollowUp(horse);
        boolean locked = locks.isLocked(horse);
        Mode mode = date != null ? Mode.APPOINTMENT : p != null ? p.getMode() : tracking || locked ? Mode.DAILY : Mode.NONE;
        String status;
        if (!tracking && !locked) status = "CLOSED";
        else if (!tracking && exam != null && Boolean.TRUE.equals(exam.getRecovered())) {
            mode = Mode.NONE;
            status = "WAITING_UNLOCK";
        }
        else if (date != null) status = date.isBefore(today) ? "OVERDUE" : date.equals(today) ? "DUE" : "SCHEDULED";
        else if (p != null && p.recurring() && today.isAfter(p.getEndDate())) status = "REVIEW_REQUIRED";
        else if (p != null && p.recurring() && today.isBefore(p.getStartDate())) status = "SCHEDULED";
        else status = "ACTIVE";
        return new View(exam == null ? null : exam.getId(), mode, p == null ? null : p.getStartDate(),
                p == null ? null : p.getEndDate(), p == null ? null : p.getIntervalDays(),
                p == null ? null : p.getShiftType(), p == null ? null : p.getStage(),
                p == null ? null : p.getNote(), date, status, p != null || date != null,
                date == null && p != null && p.recurring() && !status.equals("CLOSED") ? nextDate(p, today) : null);
    }

    private LocalDate nextDate(TreatmentMonitoringPlan p, LocalDate today) {
        var from = LocalTime.now(clock).isBefore(p.getShiftType().start()) ? today : today.plusDays(1);
        var first = p.getStartDate();
        if (from.isAfter(p.getEndDate())) return null;
        long delta = Math.max(0L, java.time.temporal.ChronoUnit.DAYS.between(first, from));
        long step = p.getIntervalDays();
        var next = first.plusDays(((delta + step - 1) / step) * step);
        if (next.getDayOfWeek() == DayOfWeek.SUNDAY) next = next.plusDays(step);
        return next.isAfter(p.getEndDate()) ? null : next;
    }

    void validateDate(LocalDate date) {
        if (date != null && (date.isBefore(LocalDate.now(clock)) || date.getDayOfWeek() == DayOfWeek.SUNDAY)) {
            throw ApiException.badRequest("Ngày hẹn phải từ hôm nay và không phải Chủ nhật.");
        }
    }

    void requireAppointmentDue(Long id) {
        var exam = latest(id);
        if (exam == null || exam.getFollowUpDate() == null) return;
        if (!appointmentDue(exam, LocalDateTime.now(clock))) {
            throw ApiException.conflict("Chưa đến ngày hoặc ca tái khám đã hẹn.");
        }
    }

    boolean appointmentDue(MedicalRecord exam, LocalDateTime now) {
        var date = exam.getFollowUpDate();
        if (date == null || date.isBefore(now.toLocalDate())) return true;
        if (date.isAfter(now.toLocalDate())) return false;
        var schedule = plan(exam);
        return schedule == null || schedule.getShiftType() == null
                || !now.toLocalTime().isBefore(schedule.getShiftType().start());
    }

    void save(MedicalRecord exam, Monitoring req) {
        if (req == null) return;
        var horse = exam.getHorse();
        var mode = req.mode();
        var date = exam.getFollowUpDate();
        if ((mode == Mode.APPOINTMENT) != (date != null)) {
            throw ApiException.badRequest("Chỉ hình thức hẹn tái khám mới được và phải có ngày hẹn.");
        }
        if (Boolean.TRUE.equals(exam.getRecovered()) && mode != Mode.NONE) {
            throw ApiException.badRequest("Phiếu hồi phục không kèm kế hoạch điều trị mới.");
        }
        if (mode == Mode.NONE && (HorseTreatmentService.needsFollowUp(horse)
                || locks.isLocked(horse) && !Boolean.TRUE.equals(exam.getRecovered()))) {
            throw ApiException.conflict("Ngựa còn cần điều trị hoặc đang khóa tập. Vui lòng chọn kế hoạch theo dõi.");
        }
        var today = LocalDate.now(clock);
        boolean repeat = mode == Mode.DAILY || mode == Mode.INTERVAL;
        if (repeat) {
            if (req.startDate() == null || req.endDate() == null || req.shiftType() == null
                    || req.startDate().isBefore(today) || req.endDate().isBefore(req.startDate())
                    || req.startDate().getDayOfWeek() == DayOfWeek.SUNDAY) {
                throw ApiException.badRequest("Chọn ca và khoảng ngày hợp lệ, không bắt đầu vào Chủ nhật.");
            }
            if (mode == Mode.INTERVAL && (req.intervalDays() == null || req.intervalDays() < 2)) {
                throw ApiException.badRequest("Chu kỳ phải từ hai ngày.");
            }
            horse.setTreatmentFollowUp(true);
        }
        plans.save(TreatmentMonitoringPlan.builder().record(exam).mode(mode).stage(req.stage()).note(req.note())
                .startDate(repeat ? req.startDate() : null).endDate(repeat ? req.endDate() : null)
                .intervalDays(repeat ? (mode == Mode.DAILY ? Integer.valueOf(1) : req.intervalDays()) : null)
                .shiftType(mode == Mode.NONE ? null : req.shiftType()).build());
    }
}
