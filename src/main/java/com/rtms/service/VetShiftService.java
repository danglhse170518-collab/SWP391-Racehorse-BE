package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.VetShiftRequest;
import com.rtms.dto.response.VetShiftResponse;
import com.rtms.entity.ClubHoliday;
import com.rtms.entity.HorseAdmission;
import com.rtms.entity.User;
import com.rtms.entity.VetShift;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.ShiftType;
import com.rtms.exception.ApiException;
import com.rtms.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class VetShiftService {
    private static final int MAX_VETS = 3;
    private final VetShiftRepository shifts;
    private final ClubHolidayRepository holidays;
    private final UserRepository users;
    private final RoleRepository roles;
    private final HorseAdmissionRepository admissions;
    private final NotificationService notifications;

    @Transactional(readOnly = true)
    public List<VetShiftResponse> week(LocalDate date, AuthUser actor) {
        LocalDate monday = monday(date);
        Long vetId = actor.role() == RoleCode.VETERINARIAN ? actor.id() : null;
        return shifts.calendar(monday, monday.plusDays(6), vetId).stream().map(VetShiftResponse::from).toList();
    }

    public VetShiftResponse create(VetShiftRequest request) {
        lockCalendar();
        User vet = validateSlot(request, null);
        return VetShiftResponse.from(shifts.save(new VetShift(vet, request.shiftDate(), request.shiftType())));
    }

    public VetShiftResponse update(long id, VetShiftRequest request) {
        lockCalendar();
        VetShift shift = shift(id);
        User vet = validateSlot(request, id);
        if (!shift.getVet().getId().equals(vet.getId()) || !shift.getShiftDate().equals(request.shiftDate())
                || shift.getShiftType() != request.shiftType()) {
            notifyRemoval(shift);
        }
        shift.setVet(vet);
        shift.setShiftDate(request.shiftDate());
        shift.setShiftType(request.shiftType());
        return VetShiftResponse.from(shift);
    }

    public void delete(long id) {
        lockCalendar();
        VetShift shift = shift(id);
        notifyRemoval(shift);
        shifts.delete(shift);
    }

    /** Fill missing slots and keep existing assignments. Within each slot, choose among the lightest weekly loads. */
    public List<VetShiftResponse> generateWeek(LocalDate date) {
        lockCalendar();
        LocalDate monday = monday(date);
        List<VetShift> week = shifts.calendar(monday, monday.plusDays(6), null);
        List<User> vets = users.findByRole_CodeAndActiveTrue(RoleCode.VETERINARIAN);
        Map<Long, Integer> load = new HashMap<>();
        week.forEach(s -> load.merge(s.getVet().getId(), 1, Integer::sum));
        Set<LocalDate> closedDates = new HashSet<>();
        holidays.findAllById(monday.datesUntil(monday.plusDays(7)).toList()).forEach(h -> closedDates.add(h.getDate()));

        for (LocalDate day : monday.datesUntil(monday.plusDays(7)).toList()) {
            if (closedDates.contains(day)) continue;
            boolean sunday = day.getDayOfWeek() == DayOfWeek.SUNDAY;
            User emergencyVet = sunday ? week.stream().filter(s -> day.equals(s.getShiftDate()))
                    .map(VetShift::getVet).filter(User::isActive).findFirst().orElse(null) : null;
            for (ShiftType type : ShiftType.values()) {
                List<VetShift> existing = shifts.findByShiftDateAndShiftTypeAndVet_ActiveTrue(day, type);
                if (!existing.isEmpty()) continue;
                if (vets.isEmpty()) throw ApiException.conflict("Chưa có bác sĩ thú y đang hoạt động để xếp lịch.");
                User vet = emergencyVet != null ? emergencyVet
                        : lightest(vets, candidate -> load.getOrDefault(candidate.getId(), 0));
                if (sunday) emergencyVet = vet;
                shifts.save(new VetShift(vet, day, type));
                load.merge(vet.getId(), 1, Integer::sum);
            }
        }
        return shifts.calendar(monday, monday.plusDays(6), null).stream().map(VetShiftResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public List<ClubHoliday> holidays() {
        return holidays.findAll(org.springframework.data.domain.Sort.by("date"));
    }

    public ClubHoliday saveHoliday(LocalDate date, String name) {
        lockCalendar();
        if (!shifts.calendar(date, date, null).isEmpty()) {
            throw ApiException.conflict("Hãy chuyển hoặc xóa các ca trực của ngày này trước khi khai báo ngày lễ.");
        }
        return holidays.save(new ClubHoliday(date, name.trim()));
    }

    public void deleteHoliday(LocalDate date) {
        lockCalendar();
        holidays.deleteById(date);
    }

    public void requireWorkday(LocalDate date, ShiftType type) {
        if (date == null || type == null) throw ApiException.badRequest("Vui lòng chọn ngày và buổi hẹn.");
        if (date.getDayOfWeek() == DayOfWeek.SUNDAY || holidays.existsById(date)) {
            throw ApiException.badRequest("Không nhận lịch khám thường vào Chủ nhật hoặc ngày lễ.");
        }
    }

    public User chooseForAdmission(LocalDate date, ShiftType type, Long requestedVetId, Long admissionId) {
        lockCalendar();
        requireWorkday(date, type);
        LocalDateTime now = LocalDateTime.now();
        List<User> candidates = shifts.findByShiftDateAndShiftTypeAndVet_ActiveTrue(date, type).stream()
                .map(VetShift::getVet).filter(vet -> !vet.isLocked(now)).toList();
        if (requestedVetId != null) {
            return candidates.stream().filter(v -> v.getId().equals(requestedVetId)).findFirst()
                    .orElseThrow(() -> ApiException.conflict("Bác sĩ được chọn phải đang hoạt động và trực buổi hẹn."));
        }
        if (candidates.isEmpty()) throw ApiException.conflict("Chưa có bác sĩ trực buổi hẹn. Hãy bổ sung lịch trực.");
        return lightest(candidates, vet -> admissions.countUnfinishedForVet(vet.getId(), admissionId));
    }

    public boolean isOnDuty(Long vetId, LocalDate date, ShiftType type) {
        return date != null && type != null && shifts.existsByVet_IdAndShiftDateAndShiftType(vetId, date, type);
    }

    public void notifyVetUnavailable(User vet) {
        lockCalendar();
        admissions.unfinishedForVet(vet.getId()).forEach(this::notifyManager);
    }

    void lockCalendar() {
        roles.lockByCode(RoleCode.VETERINARIAN).orElseThrow();
    }

    private User validateSlot(VetShiftRequest request, Long currentId) {
        LocalDate day = request.shiftDate();
        if (day != null && day.getDayOfWeek() == DayOfWeek.SUNDAY && request.shiftType() != null) {
            if (holidays.existsById(day)) throw ApiException.badRequest("Không xếp ca ngày lễ.");
            if (shifts.calendar(day, day, null).stream().anyMatch(s -> !s.getId().equals(currentId)
                    && s.getVet().isActive() && !s.getVet().getId().equals(request.vetId()))) {
                throw ApiException.conflict("Chủ nhật chỉ có một bác sĩ trực cấp cứu cho cả ngày.");
            }
        } else {
            requireWorkday(day, request.shiftType());
        }
        User vet = users.findById(request.vetId())
                .filter(u -> u.isActive() && u.getRole().getCode() == RoleCode.VETERINARIAN)
                .orElseThrow(() -> ApiException.badRequest("Cần chọn bác sĩ thú y đang hoạt động."));
        var others = shifts.findByShiftDateAndShiftTypeAndVet_ActiveTrue(request.shiftDate(), request.shiftType())
                .stream().filter(s -> !s.getId().equals(currentId)).toList();
        if (others.stream().anyMatch(s -> s.getVet().getId().equals(vet.getId()))) {
            throw ApiException.conflict("Bác sĩ đã có ca trực này.");
        }
        if (others.size() >= MAX_VETS) throw ApiException.conflict("Mỗi ca có tối đa 3 bác sĩ đang hoạt động.");
        return vet;
    }

    private VetShift shift(long id) {
        return shifts.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy ca trực."));
    }

    private void notifyRemoval(VetShift shift) {
        admissions.unfinishedForVet(shift.getVet().getId()).stream()
                .filter(a -> shift.getShiftDate().equals(a.getArrivalDate()) && shift.getShiftType() == a.getShiftType())
                .forEach(this::notifyManager);
    }

    private void notifyManager(HorseAdmission admission) {
        String action = admission.getExamRecord() == null
                ? "Vui lòng đổi bác sĩ hoặc đổi buổi hẹn."
                : "Phiếu đã được ghi và đang chờ kết luận. Vui lòng kiểm tra với bác sĩ.";
        notifications.notifyRole(RoleCode.CLUB_MANAGER, "Cần kiểm tra lịch khám nhập chuồng",
                "Bác sĩ được giao hồ sơ " + admission.getHorse().getCode()
                        + " không còn khả dụng trong lịch trực. " + action,
                "/manager/admissions/" + admission.getId());
    }

    private static LocalDate monday(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private static User lightest(List<User> candidates, java.util.function.ToLongFunction<User> workload) {
        List<User> shuffled = new ArrayList<>(candidates);
        Collections.shuffle(shuffled, ThreadLocalRandom.current());
        List<Long> loads = shuffled.stream().map(workload::applyAsLong).toList();
        return shuffled.get(loads.indexOf(Collections.min(loads)));
    }
}
