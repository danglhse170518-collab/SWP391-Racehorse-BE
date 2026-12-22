package com.rtms.service;

import com.rtms.entity.*;
import com.rtms.entity.InjuryCheck.Decision;
import com.rtms.entity.InjuryCheck.Finding;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.repository.*;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InjuryCheckService {
    private final HorseRepository horses;
    private final UserRepository users;
    private final TrainingLockRepository locks;
    private final InjuryCheckRepository checks;
    private final TreatmentMonitoringService monitoring;
    private final InjuryCheckPlanRepository plans;
    private final MedicalRecordRepository medical;
    private final Clock clock;
    private final AuditLogService audit;

    public record PlanRequest(@NotBlank @Size(max = 100) String stage, @NotNull ShiftType shift,
                              @NotNull LocalDate effectiveFrom,
                              @NotNull @Size(max = 30) List<@NotBlank @Size(max = 120) String> labels) {}
    public record Template(Long id, Long recordId, String stage, ShiftType shift,
                           LocalDate effectiveFrom, List<String> labels, Long authorId) {
        static Template from(InjuryCheckPlan p) {
            return new Template(p.getId(), p.getRecord().getId(), p.getStage(), p.getShift(),
                    p.getEffectiveFrom(), List.copyOf(p.getLabels()), p.getAuthor().getId());
        }
    }

    public record Item(@NotBlank @Size(max = 120) String label, @NotNull Finding finding,
                       @Size(max = 500) String note) {}

    public record Form(Finding appetite, Finding behavior, Finding injurySite, Finding discomfort,
                       Finding mobility, @NotNull Decision decision, @NotBlank @Size(max = 1000) String note,
                       @Size(max = 30) List<@NotNull @jakarta.validation.Valid Item> items) {
        public Form {
            if (items == null) items = List.of();
        }

        public Form(Finding appetite, Finding behavior, Finding injurySite, Finding discomfort,
                    Finding mobility, Decision decision, String note) {
            this(appetite, behavior, injurySite, discomfort, mobility, decision, note, List.of());
        }
    }

    private static Finding result(Finding finding) {
        return finding == null ? Finding.NOT_ASSESSED : finding;
    }

    private static List<InjuryCheck.Item> validateItems(Form form) {
        var core = Arrays.asList(form.appetite(), form.behavior(), form.injurySite(), form.discomfort(), form.mobility());
        if (core.stream().allMatch(Objects::isNull) && form.items().isEmpty()) {
            throw ApiException.badRequest("Cần ít nhất một mục kiểm tra.");
        }
        var labels = new HashSet<String>();
        var items = new ArrayList<InjuryCheck.Item>();
        for (var item : form.items()) {
            String label = item.label().strip().replaceAll("\\s+", " ");
            if (!labels.add(label.toLowerCase(Locale.ROOT))) {
                throw ApiException.badRequest("Tên mục kiểm tra bị trùng: " + label);
            }
            items.add(new InjuryCheck.Item(label, item.finding(), item.note() == null ? null : item.note().strip()));
        }
        if (form.decision() == Decision.READY_FOR_CLEARANCE &&
                (core.stream().anyMatch(f -> f != Finding.NORMAL)
                        || items.stream().anyMatch(i -> i.getFinding() != Finding.NORMAL))) {
            throw ApiException.badRequest("Cần đủ 5 mục gốc và mọi mục bổ sung đều bình thường để đề nghị mở khóa.");
        }
        return items;
    }

    public record Entry(Long id, Long horseId, Long lockId, Long vetId, String vetName,
                        LocalDateTime checkedAt, LocalDate checkDate, ShiftType shift, boolean supplemental,
                        Template template, Form answers) {
        static Entry from(InjuryCheck c) {
            return new Entry(c.getId(), c.getHorse().getId(), lockIdOf(c), c.getVet().getId(),
                    c.getVet().getFullName(), c.getCheckedAt(), c.checkDate(), c.checkShift(), c.getSupplementDate() != null,
                    c.getPlan() == null ? null : Template.from(c.getPlan()), new Form(c.getAppetite(), c.getBehavior(),
                    c.getInjurySite(), c.getDiscomfort(), c.getMobility(), c.getDecision(), c.getNote(),
                    c.getItems().stream().map(i -> new Item(i.getLabel(), i.getFinding(), i.getNote())).toList()));
        }
    }

    public record ShiftCheck(Template template, Long checkId, String status) {}
    public record Daily(Long horseId, String horseName, LocalDate date, String status, Long checkId,
                        Decision decision, ShiftType shift, List<ShiftCheck> shifts) {}
    public record Clearance(LocalDate date, ShiftType shift, Template template) {}
    public record Week(LocalDate monday, List<Daily> days, List<Entry> history, Template currentTemplate, Clearance clearance) {}

    private static Long lockIdOf(InjuryCheck c) {
        return c.getTrainingLock() == null ? null : c.getTrainingLock().getId();
    }

    private TrainingLock current(Long id) {
        return locks.findByHorse_IdAndLiftedAtIsNull(id).stream()
                .max(Comparator.comparing(TrainingLock::getId)).orElse(null);
    }

    private boolean tracking(Horse h, TrainingLock active) {
        return h.getLifeStatus() == LifeStatus.ACTIVE && !h.isDeleted()
                && (active != null || h.isTrainingLocked() || HorseTreatmentService.needsFollowUp(h));
    }

    private List<InjuryCheck> between(Long id, LocalDate start, LocalDate endExclusive) {
        return checks.forSchedule(id, start.atStartOfDay(), endExclusive.atStartOfDay(), start, endExclusive);
    }

    public Week week(Long id, LocalDate date) {
        var h = horses.findById(id).filter(x -> !x.isDeleted())
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        return week(h, date);
    }

    Week week(Horse h, LocalDate date) {
        var monday = date.with(DayOfWeek.MONDAY);
        var now = LocalDateTime.now(clock);
        var today = now.toLocalDate();
        var active = current(h.getId());
        var history = between(h.getId(), monday, monday.plusWeeks(1));
        var days = new ArrayList<Daily>();
        var lastExam = monitoring.latest(h.getId());
        var schedule = monitoring.plan(lastExam);
        if (tracking(h, active) && (lastExam == null || lastExam.getFollowUpDate() == null)
                && (lastExam == null || !Boolean.TRUE.equals(lastExam.getRecovered()) || HorseTreatmentService.needsFollowUp(h))
                && (schedule == null || schedule.recurring())) {
            Long lockId = active == null ? null : active.getId();
            var since = active != null ? active.getPlacedAt().toLocalDate()
                    : medical.findFirstByHorse_IdAndExamTypeInOrderByExamDateDescIdDesc(h.getId(),
                            List.of(ExamType.INCIDENT, ExamType.FOLLOW_UP))
                    .map(r -> r.getExamDate().toLocalDate()).orElse(today);
            var versions = versions(h, active, monday.plusDays(6));
            for (var day : monday.datesUntil(monday.plusWeeks(1)).toList()) {
                if (day.getDayOfWeek() == DayOfWeek.SUNDAY) continue;
                if (schedule == null ? day.isBefore(since) : !schedule.scheduled(day)) continue;
                var latest = history.stream().filter(c -> Objects.equals(lockId, lockIdOf(c))
                        && c.checkDate().equals(day)
                        && (schedule == null || c.checkShift() == schedule.getShiftType()))
                        .findFirst().orElse(null);
                ShiftType scheduledShift = schedule == null ? null : schedule.getShiftType();
                String status = slotStatus(day, scheduledShift, now, latest != null);
                var byShift = new ArrayList<ShiftCheck>();
                for (var shift : ShiftType.values()) {
                    if (schedule != null && shift != schedule.getShiftType()) continue;
                    var plan = selected(versions, day, shift);
                    if (plan == null || plan.getLabels().isEmpty()) continue;
                    var done = history.stream().filter(c -> c.checkDate().equals(day) && c.checkShift() == shift
                            && Objects.equals(lockId, lockIdOf(c))).findFirst().orElse(null);
                    String state = slotStatus(day, shift, now, done != null);
                    byShift.add(new ShiftCheck(Template.from(plan), done == null ? null : done.getId(), state));
                }
                if (!byShift.isEmpty()) {
                    status = byShift.stream().anyMatch(x -> x.status().equals("DUE")) ? "DUE"
                            : byShift.stream().anyMatch(x -> x.status().equals("MISSED")) ? "MISSED"
                            : byShift.stream().anyMatch(x -> x.status().equals("UPCOMING")) ? "UPCOMING" : "DONE";
                }
                days.add(new Daily(h.getId(), h.getName(), day, status,
                        latest == null ? null : latest.getId(), latest == null ? null : latest.getDecision(), scheduledShift, byShift));
            }
        }
        Clearance clearance = null;
        if (monday.equals(today.with(DayOfWeek.MONDAY)) && canAssessClearance(h, active, lastExam, now)) {
            var shift = ShiftType.of(now.toLocalTime());
            var template = selected(versions(h, active, today), today, shift);
            clearance = new Clearance(today, shift, template == null ? null : Template.from(template));
        }
        var required = tracking(h, active)
                ? selected(versions(h, active, today), today, ShiftType.of(now.toLocalTime())) : null;
        return new Week(monday, days, history.stream().map(Entry::from).toList(),
                required == null || required.getLabels().isEmpty() ? null : Template.from(required), clearance);
    }

    private boolean canAssessClearance(Horse horse, TrainingLock active, MedicalRecord exam, LocalDateTime now) {
        return active != null && tracking(horse, active) && exam != null
                && monitoring.appointmentDue(exam, now)
                && (exam.getFollowUpDate() != null || (exam.getExamType() == ExamType.FOLLOW_UP
                && Boolean.TRUE.equals(exam.getRecovered()) && !HorseTreatmentService.needsFollowUp(horse)
                && exam.getId() > active.getRecord().getId() && !exam.getExamDate().isBefore(active.getPlacedAt())))
                && between(horse.getId(), now.toLocalDate(), now.toLocalDate().plusDays(1)).stream()
                    .noneMatch(c -> c.getSupplementDate() == null && active.getId().equals(lockIdOf(c))
                            && ShiftType.of(c.getCheckedAt().toLocalTime()) == ShiftType.of(now.toLocalTime()))
                && now.getDayOfWeek() != DayOfWeek.SUNDAY
                && "DUE".equals(slotStatus(now.toLocalDate(), ShiftType.of(now.toLocalTime()), now, false));
    }

    private static String slotStatus(LocalDate day, ShiftType shift, LocalDateTime now, boolean done) {
        if (done) return "DONE";
        int order = day.compareTo(now.toLocalDate());
        if (order == 0) {
            LocalTime time = now.toLocalTime();
            LocalTime start = shift == null ? ShiftType.MORNING.start() : shift.start();
            LocalTime end = shift == null ? ShiftType.AFTERNOON.end() : shift.end();
            if (time.isBefore(start)) return "UPCOMING";
            if (!time.isBefore(end)) return "MISSED";
            if (shift == null && !time.isBefore(ShiftType.MORNING.end())
                    && time.isBefore(ShiftType.AFTERNOON.start())) return "UPCOMING";
        }
        return order < 0 ? "MISSED" : order > 0 ? "UPCOMING" : "DUE";
    }

    private User authorizedVet(Horse h, Long vetId) {
        var vet = users.findById(vetId).filter(v -> v.isActive() && v.getRole().getCode() == RoleCode.VETERINARIAN)
                .orElseThrow(() -> ApiException.forbidden("Cần bác sĩ đang hoạt động."));
        CareAccess.requirePrimaryVet(h, vetId);
        return vet;
    }

    private MedicalRecord episode(Horse h, TrainingLock active) {
        if (active != null) return active.getRecord();
        return medical.findFirstByHorse_IdAndExamTypeInOrderByExamDateDescIdDesc(h.getId(), List.of(ExamType.INCIDENT))
                .orElseGet(() -> medical.findFirstByHorse_IdOrderByExamDateDescIdDesc(h.getId()).orElse(null));
    }

    private List<InjuryCheckPlan> versions(Horse h, TrainingLock active, LocalDate through) {
        var record = episode(h, active);
        return record == null ? List.of() : plans.findByRecord_IdAndEffectiveFromLessThanEqualOrderByEffectiveFromDescIdDesc(
                record.getId(), through);
    }

    private static InjuryCheckPlan selected(List<InjuryCheckPlan> versions, LocalDate day, ShiftType shift) {
        return versions.stream().filter(p -> p.getShift() == shift && !p.getEffectiveFrom().isAfter(day))
                .findFirst().orElse(null);
    }

    @Transactional
    public Template plan(Long id, Long vetId, PlanRequest request) {
        var horse = horses.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        var active = current(id);
        if (!tracking(horse, active)) throw ApiException.conflict("Ngựa không trong đợt theo dõi.");
        var now = LocalDateTime.now(clock);
        var vet = authorizedVet(horse, vetId);
        var record = episode(horse, active);
        if (record == null) throw ApiException.conflict("Cần lập bệnh án trước khi tạo mẫu.");
        if (request.effectiveFrom().isBefore(now.toLocalDate()) ||
                (request.effectiveFrom().equals(now.toLocalDate()) && request.shift() == ShiftType.MORNING
                        && ShiftType.of(now.toLocalTime()) == ShiftType.AFTERNOON)) {
            throw ApiException.badRequest("Không thể thay đổi mẫu của ca đã qua.");
        }
        var labels = new ArrayList<String>();
        var seen = new HashSet<String>();
        for (var raw : request.labels()) {
            String label = raw.strip().replaceAll("\\s+", " ");
            if (!seen.add(label.toLowerCase(Locale.ROOT))) throw ApiException.badRequest("Tên mục kiểm tra bị trùng.");
            labels.add(label);
        }
        var plan = plans.save(InjuryCheckPlan.builder().record(record).author(vet).createdAt(now)
                .effectiveFrom(request.effectiveFrom()).shift(request.shift()).stage(request.stage().strip())
                .labels(labels).build());
        audit.log(vet, "INJURY_CHECK_PLAN", "injury_check_plans", plan.getId(), plan.getStage());
        return Template.from(plan);
    }

    @Transactional
    public Entry submit(Long id, Long vetId, Form form) {
        return submit(id, vetId, form, null);
    }

    @Transactional
    public Entry submit(Long id, Long vetId, Form form, Long planId) {
        return recordCheck(id, vetId, form, planId, null, null, Purpose.CURRENT);
    }

    @Transactional
    public Entry submitCurrent(Long id, Long vetId, Form form, Long planId, LocalDate date, ShiftType shift) {
        return recordCheck(id, vetId, form, planId, date, shift, Purpose.CURRENT);
    }

    @Transactional
    public Entry supplement(Long id, Long vetId, Form form, Long planId, LocalDate date, ShiftType shift) {
        return recordCheck(id, vetId, form, planId, date, shift, Purpose.SUPPLEMENT);
    }

    private enum Purpose { CURRENT, SUPPLEMENT, CLEARANCE }

    @Transactional
    public Entry clearance(Long id, Long vetId, Form form, Long planId) {
        return recordCheck(id, vetId, form, planId, null, null, Purpose.CLEARANCE);
    }

    private void requireSlot(Horse horse, LocalDate date, ShiftType shift, LocalDateTime now, String expected) {
        if (date == null || shift == null || !expected.equals(slotStatus(date, shift, now, false))) {
            throw ApiException.conflict("Không đúng thời gian ghi phiếu. Hãy tải lại lịch.");
        }
        var day = week(horse, date).days().stream().filter(d -> d.date().equals(date)).findFirst()
                .orElseThrow(() -> ApiException.conflict("Ngày này không thuộc lịch theo dõi hiện tại."));
        boolean valid = day.shifts().isEmpty()
                ? expected.equals(day.status()) && (day.shift() == null || day.shift() == shift)
                : day.shifts().stream().anyMatch(s -> s.template().shift() == shift && expected.equals(s.status()));
        if (!valid) throw ApiException.conflict("Ca này không có lịch phù hợp hoặc đã có phiếu.");
    }

    private Entry recordCheck(Long id, Long vetId, Form form, Long planId, LocalDate date, ShiftType shift, Purpose purpose) {
        boolean late = purpose == Purpose.SUPPLEMENT;
        var h = horses.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        var active = current(id);
        if (!tracking(h, active)) throw ApiException.conflict("Ngựa không trong đợt theo dõi.");
        var now = LocalDateTime.now(clock);
        var vet = authorizedVet(h, vetId);
        if (late) {
            requireSlot(h, date, shift, now, "MISSED");
        } else {
            if ((date != null && !date.equals(now.toLocalDate())) ||
                    (shift != null && shift != ShiftType.of(now.toLocalTime()))) {
                throw ApiException.conflict("Ngày hoặc ca không còn phù hợp. Hãy tải lại lịch.");
            }
            date = now.toLocalDate();
            shift = ShiftType.of(now.toLocalTime());
            if (purpose == Purpose.CURRENT) {
                requireSlot(h, date, shift, now, "DUE");
            } else if (form == null || form.decision() != Decision.READY_FOR_CLEARANCE || !canAssessClearance(h, active, monitoring.latest(id), now)) {
                throw ApiException.conflict("Không đủ điều kiện ghi phiếu đánh giá mở khóa trong ca này.");
            }
        }
        var template = selected(versions(h, active, date), date, shift);
        if (planId != null && (template == null || !template.getId().equals(planId))) {
            throw ApiException.conflict("Mẫu không còn áp dụng cho ngựa hoặc ca này. Hãy tải lại lịch.");
        }
        var items = validateItems(form);
        if (template != null) {
            var supplied = items.stream().map(i -> i.getLabel().toLowerCase(Locale.ROOT)).toList();
            for (var label : template.getLabels()) {
                if (!supplied.contains(label.toLowerCase(Locale.ROOT))) {
                    throw ApiException.badRequest("Thiếu mục của ca này: " + label);
                }
            }
        }
        var saved = checks.save(InjuryCheck.builder().plan(template).horse(h).trainingLock(active).vet(vet).checkedAt(now)
                .supplementDate(late ? date : null).supplementShift(late ? shift : null)
                .appetite(result(form.appetite())).behavior(result(form.behavior())).injurySite(result(form.injurySite()))
                .discomfort(result(form.discomfort())).mobility(result(form.mobility()))
                .items(items).decision(form.decision()).note(form.note().strip()).build());
        // Historical observations must not change today's clearance or reopen a recovered case.
        if (!late && form.decision() != Decision.READY_FOR_CLEARANCE) h.setTreatmentFollowUp(true);
        audit.log(vet, late ? "INJURY_CHECK_SUPPLEMENT" : "INJURY_CHECK", "injury_checks", saved.getId(),
                late ? date + " " + shift + " " + form.decision() : form.decision().name());
        return Entry.from(saved);
    }

    InjuryCheck requireClearance(Long horseId) {
        monitoring.requireAppointmentDue(horseId);
        var active = current(horseId);
        Long lockId = active == null ? null : active.getId();
        var today = LocalDate.now(clock);
        var latest = between(horseId, today, today.plusDays(1)).stream()
                .filter(c -> c.getSupplementDate() == null && Objects.equals(lockIdOf(c), lockId)).findFirst()
                .orElseThrow(() -> ApiException.conflict("Cần checklist hôm nay cho đợt khóa hiện tại."));
        var currentPlan = selected(versions(latest.getHorse(), active, today), today, ShiftType.of(LocalTime.now(clock)));
        if (currentPlan != null && !currentPlan.getLabels().isEmpty()
                && (latest.getPlan() == null || !currentPlan.getId().equals(latest.getPlan().getId()))) {
            throw ApiException.conflict("Cần hoàn thành mẫu checklist hiện hành của ca này.");
        }
        if (latest.getDecision() != Decision.READY_FOR_CLEARANCE) {
            throw ApiException.conflict("Checklist mới nhất chưa đề nghị mở khóa tập luyện.");
        }
        return latest;
    }
}
