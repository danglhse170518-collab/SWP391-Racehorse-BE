package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.entity.*;
import com.rtms.entity.InjuryCheck.Finding;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.repository.*;
import com.rtms.response.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DailyHealthCheckService {
    private static final List<String> COMMON = List.of("Ăn uống", "Hành vi", "Vùng tổn thương", "Dấu hiệu đau", "Vận động");
    private final DailyHealthCheckRepository checks;
    private final HorseRepository horses;
    private final GroomAssignmentService assignments;
    private final GroomLeaveRequestRepository leaves;
    private final TreatmentMonitoringService monitoring;
    private final IncidentService incidents;
    private final AuditLogService audit;
    private final Clock clock;

    public record Item(@NotBlank @Size(max = 120) String label, @NotNull Finding finding,
                       @Size(max = 500) String note) {}
    public record Form(@NotNull LocalDate checkDate, Long recordId,
                       @NotNull @Size(min = 5, max = 35) List<@NotNull @Valid Item> items, IncidentType incidentType) {}
    public record Entry(Long id, Long horseId, Long groomId, String groomName, LocalDate checkDate,
                        LocalDateTime checkedAt, Long recordId, List<Item> items, Long incidentId) {
        static Entry from(DailyHealthCheck check) {
            var items = check.getItems().stream().map(i -> new Item(i.getLabel(), i.getFinding(), i.getNote())).toList();
            return new Entry(check.getId(), check.getHorse().getId(), check.getGroom().getId(),
                    check.getGroom().getFullName(), check.getCheckDate(), check.getCheckedAt(), check.getRecordId(),
                    items, check.getIncidentId());
        }
    }
    public record Today(Long horseId, String horseName, String horseCode, LocalDate checkDate,
                        Long recordId, LocalDate followUpDate, List<String> labels, Entry completed) {}

    static List<String> additionalLabels(List<String> labels) {
        if (labels == null) return List.of();
        var seen = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        seen.addAll(COMMON);
        var result = new ArrayList<String>();
        for (String raw : labels) {
            String label = raw.strip().replaceAll("\\s+", " ");
            if (!seen.add(label)) throw ApiException.badRequest("Trùng mục kiểm tra sức khỏe: " + label);
            result.add(label);
        }
        return result;
    }

    private Today task(Horse horse, LocalDate date) {
        var exam = HorseTreatmentService.needsFollowUp(horse) ? monitoring.latest(horse.getId()) : null;
        if (exam != null && Boolean.TRUE.equals(exam.getRecovered())) exam = null;
        var labels = new ArrayList<>(COMMON);
        if (exam != null) labels.addAll(exam.getGroomChecklist());
        var completed = checks.findByHorse_IdAndCheckDate(horse.getId(), date).map(Entry::from).orElse(null);
        return new Today(horse.getId(), horse.getName(), horse.getCode(), date, exam == null ? null : exam.getId(),
                exam == null ? null : exam.getFollowUpDate(), labels, completed);
    }

    public List<Today> today(AuthUser me) {
        var date = LocalDate.now(clock);
        if (me.role() != RoleCode.GROOM) throw ApiException.forbidden("Chỉ Groom được xem danh sách này.");
        if (onLeave(me.id(), date)) return List.of();
        return assignments.horsesCaredBy(me.id(), date).stream()
                .filter(h -> h.getAdmittedAt() == null || !date.isBefore(h.getAdmittedAt()))
                .map(h -> task(h, date)).toList();
    }

    private boolean onLeave(Long groomId, LocalDate date) {
        return !leaves.findOverlapping(groomId, List.of(GroomLeaveStatus.APPROVED), date, date).isEmpty();
    }

    private User requireGroom(Horse horse, AuthUser me, LocalDate date) {
        User groom = assignments.groomOn(horse, date);
        if (me.role() != RoleCode.GROOM || groom == null || !groom.getId().equals(me.id()) || onLeave(me.id(), date)) {
            throw ApiException.forbidden("Bạn chỉ được ghi và xem phiếu của ngựa mình đang chăm.");
        }
        return groom;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Entry submit(Long horseId, Form form, AuthUser me) {
        var horse = horses.findForUpdate(horseId).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        var now = LocalDateTime.now(clock);
        var date = now.toLocalDate();
        var groom = requireGroom(horse, me, date);
        if (horse.getLifeStatus() != LifeStatus.ACTIVE || horse.getStall() == null
                || horse.getAdmittedAt() != null && date.isBefore(horse.getAdmittedAt())) {
            throw ApiException.conflict("Chỉ kiểm tra ngựa đang ở câu lạc bộ.");
        }
        if (!date.equals(form.checkDate())) throw ApiException.badRequest("Chỉ được ghi phiếu cho hôm nay.");
        var current = task(horse, date);
        if (current.completed() != null) throw ApiException.conflict("Ngựa này đã có phiếu sức khỏe hôm nay.");
        if (!Objects.equals(current.recordId(), form.recordId())) {
            throw ApiException.conflict("Chỉ định đã thay đổi. Vui lòng tải lại phiếu.");
        }
        var remaining = new HashSet<>(current.labels());
        var answers = new ArrayList<InjuryCheck.Item>();
        for (Item item : form.items()) {
            if (!remaining.remove(item.label())) {
                throw ApiException.badRequest("Mục kiểm tra bị trùng hoặc không thuộc phiếu hôm nay.");
            }
            if (item.finding() == Finding.NOT_ASSESSED && CareAccess.isBlank(item.note())) {
                throw ApiException.badRequest("Ghi rõ lý do chưa kiểm tra mục " + item.label() + ".");
            }
            answers.add(new InjuryCheck.Item(item.label(), item.finding(), item.note() == null ? null : item.note().strip()));
        }
        if (!remaining.isEmpty()) throw ApiException.badRequest("Cần ghi đủ các mục kiểm tra.");
        String abnormal = answers.stream().filter(i -> i.getFinding() == Finding.ABNORMAL)
                .map(i -> i.getLabel() + (CareAccess.isBlank(i.getNote()) ? "" : " (" + i.getNote() + ")"))
                .collect(Collectors.joining(", "));
        if (abnormal.isEmpty() && form.incidentType() != null) {
            throw ApiException.badRequest("Chỉ chọn loại sự cố khi có dấu hiệu bất thường.");
        }
        Long incidentId = abnormal.isEmpty() ? null
                : incidents.reportDailyCheck(horse, groom, form.incidentType(), abnormal);
        var saved = checks.save(DailyHealthCheck.builder().horse(horse).groom(groom).checkDate(date)
                .checkedAt(now).recordId(current.recordId()).items(answers).incidentId(incidentId).build());
        audit.log(groom, "GROOM_DAILY_HEALTH", "daily_health_checks", saved.getId(), horse.getCode());
        return Entry.from(saved);
    }

    public PageResponse<Entry> history(Long horseId, AuthUser me, int page, int size) {
        var horse = horses.findById(horseId).filter(h -> !h.isDeleted())
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        if (me.role() == RoleCode.VETERINARIAN) {
            CareAccess.requirePrimaryVet(horse, me.id());
        } else {
            requireGroom(horse, me, LocalDate.now(clock));
        }
        if (page < 0 || size < 1 || size > 100) throw ApiException.badRequest("Trang hoặc số dòng không hợp lệ.");
        return PageResponse.of(checks.findByHorse_IdOrderByCheckDateDesc(horseId, PageRequest.of(page, size)), Entry::from);
    }
}
