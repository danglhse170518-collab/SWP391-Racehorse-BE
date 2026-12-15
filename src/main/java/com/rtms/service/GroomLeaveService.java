package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.ApproveGroomLeaveRequest;
import com.rtms.dto.request.CreateGroomLeaveRequest;
import com.rtms.dto.request.GroomReturnRequest;
import com.rtms.dto.response.GroomCoverageResponse;
import com.rtms.dto.response.GroomLeaveResponse;
import com.rtms.dto.response.GroomWorkloadResponse;
import com.rtms.entity.GroomCoverage;
import com.rtms.entity.GroomLeaveRequest;
import com.rtms.entity.Horse;
import com.rtms.entity.User;
import com.rtms.entity.enums.GroomLeaveStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.GroomCoverageRepository;
import com.rtms.repository.GroomLeaveRequestRepository;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** Groom báo nghỉ; Manager duyệt, chọn thời hạn và người trực thay cho từng ngựa; Groom quay lại thì kết thúc. */
@Service
@RequiredArgsConstructor
public class GroomLeaveService {
    private static final String LINK_GROOM = "/groom/leaves";

    private final GroomLeaveRequestRepository leaves;
    private final GroomCoverageRepository coverages;
    private final HorseRepository horses;
    private final UserRepository users;
    private final GroomAssignmentService assignments;
    private final NotificationService notifications;

    @Transactional
    public GroomLeaveResponse request(CreateGroomLeaveRequest req, AuthUser user) {
        User groom = users.findById(user.id()).orElseThrow();
        if (req.startDate().isBefore(LocalDate.now())) {
            throw ApiException.badRequest("Ngày bắt đầu nghỉ không được ở quá khứ.");
        }
        if (req.endDate() != null && req.endDate().isBefore(req.startDate())) {
            throw ApiException.badRequest("Ngày kết thúc phải bằng hoặc sau ngày bắt đầu.");
        }
        LocalDate end = req.endDate() == null ? GroomAssignmentService.OPEN_END : req.endDate();
        if (!leaves.findOverlapping(groom.getId(), List.of(GroomLeaveStatus.PENDING, GroomLeaveStatus.APPROVED),
                req.startDate(), end).isEmpty()) {
            throw ApiException.conflict("LEAVE_OVERLAP", "Bạn đã có yêu cầu nghỉ trùng thời gian này.");
        }
        GroomLeaveRequest l = leaves.save(GroomLeaveRequest.builder().groom(groom).startDate(req.startDate())
                .endDate(req.endDate()).reason(req.reason().trim()).status(GroomLeaveStatus.PENDING)
                .createdAt(LocalDateTime.now()).build());
        notifications.notifyRole(RoleCode.CLUB_MANAGER, "Groom báo nghỉ",
                groom.getFullName() + " xin nghỉ " + GroomAssignmentService.period(l.getStartDate(), l.getEndDate())
                        .replace("Groom chính", "Groom") + ". Lý do: " + l.getReason()
                        + ". Vui lòng bố trí người trực thay.", GroomAssignmentService.managerLink());
        return view(l, false);
    }

    @Transactional(readOnly = true)
    public List<GroomLeaveResponse> mine(AuthUser user) {
        return leaves.findByGroom_IdOrderByStartDateDescIdDesc(user.id()).stream().map(l -> view(l, false)).toList();
    }

    @Transactional(readOnly = true)
    public List<GroomLeaveResponse> list(GroomLeaveStatus status) {
        var list = status == null ? leaves.findAllByOrderByCreatedAtDescIdDesc()
                : leaves.findByStatusOrderByStartDateAscIdAsc(status);
        return list.stream().map(l -> view(l, false)).toList();
    }

    /** Manager xem kèm ngựa cần người trực thay và các Groom có thể nhận; Groom chỉ xem yêu cầu của mình. */
    @Transactional(readOnly = true)
    public GroomLeaveResponse get(Long id, AuthUser user) {
        GroomLeaveRequest l = load(id);
        if (user.role() == RoleCode.GROOM) {
            requireOwn(l, user);
            return view(l, false);
        }
        return view(l, true);
    }

    @Transactional
    public GroomLeaveResponse cancel(Long id, AuthUser user) {
        GroomLeaveRequest l = load(id);
        requireOwn(l, user);
        if (l.getStatus() != GroomLeaveStatus.PENDING) throw ApiException.conflict("Chỉ hủy được yêu cầu đang chờ duyệt.");
        l.setStatus(GroomLeaveStatus.CANCELLED);
        return view(l, false);
    }

    @Transactional
    public GroomLeaveResponse approve(Long id, ApproveGroomLeaveRequest req, AuthUser actor) {
        GroomLeaveRequest l = load(id);
        if (l.getStatus() != GroomLeaveStatus.PENDING) throw ApiException.conflict("Yêu cầu này không ở trạng thái chờ duyệt.");
        LocalDate today = LocalDate.now();
        LocalDate from = l.getStartDate().isBefore(today) ? today : l.getStartDate();
        LocalDate to = GroomAssignmentService.endOf(req.mode(), from,
                req.endDate() != null ? req.endDate() : l.getEndDate());

        List<Horse> mine = horses.findPrimaryOfGroom(l.getGroom().getId());
        Map<Long, Long> chosen = new LinkedHashMap<>();
        for (var a : req.assignments() == null ? List.<ApproveGroomLeaveRequest.CoverAssignment>of() : req.assignments()) {
            if (chosen.put(a.horseId(), a.substituteId()) != null) {
                throw ApiException.badRequest("Mỗi ngựa chỉ chọn một Groom trực thay.");
            }
        }
        Set<Long> mineIds = new HashSet<>();
        mine.forEach(h -> mineIds.add(h.getId()));
        for (Long horseId : chosen.keySet()) {
            if (!mineIds.contains(horseId)) {
                throw ApiException.badRequest("Ngựa #" + horseId + " không do " + l.getGroom().getFullName() + " phụ trách.");
            }
        }
        List<String> missing = mine.stream().filter(h -> !chosen.containsKey(h.getId())).map(Horse::getName).toList();
        if (!missing.isEmpty()) {
            throw ApiException.badRequest("Vui lòng chọn Groom trực thay cho: " + String.join(", ", missing) + ".");
        }

        User approver = users.findById(actor.id()).orElseThrow();
        List<String> done = new ArrayList<>();
        for (Horse h : mine) {
            User sub = assignments.activeGroom(chosen.get(h.getId()));
            if (sub.getId().equals(l.getGroom().getId())) {
                throw ApiException.badRequest("Groom trực thay phải khác Groom xin nghỉ.");
            }
            assignments.createCoverage(h, sub, from, to, req.mode(), l.getReason(), approver, l);
            done.add(h.getName() + ": " + sub.getFullName());
        }
        l.setStatus(GroomLeaveStatus.APPROVED);
        l.setMode(req.mode());
        l.setEndDate(to);
        l.setReviewedBy(approver);
        l.setReviewedAt(LocalDateTime.now());
        l.setReviewNote(req.note() == null || req.note().isBlank() ? null : req.note().trim());
        notifications.notify(l.getGroom(), "Yêu cầu nghỉ đã được duyệt",
                "Bạn được nghỉ " + GroomAssignmentService.period(from, to).replace("Groom chính", "bạn")
                        + (done.isEmpty() ? "." : ". Người trực thay: " + String.join("; ", done) + "."), LINK_GROOM);
        return view(l, false);
    }

    @Transactional
    public GroomLeaveResponse reject(Long id, String reason, AuthUser actor) {
        GroomLeaveRequest l = load(id);
        if (l.getStatus() != GroomLeaveStatus.PENDING) throw ApiException.conflict("Yêu cầu này không ở trạng thái chờ duyệt.");
        l.setStatus(GroomLeaveStatus.REJECTED);
        l.setReviewedBy(users.findById(actor.id()).orElseThrow());
        l.setReviewedAt(LocalDateTime.now());
        l.setReviewNote(reason.trim());
        notifications.notify(l.getGroom(), "Yêu cầu nghỉ bị từ chối",
                "Yêu cầu nghỉ từ " + l.getStartDate() + " bị từ chối: " + reason.trim(), LINK_GROOM);
        return view(l, false);
    }

    /** Groom chính quay lại (Groom tự báo hoặc Manager ghi nhận): kết thúc trực thay, việc chưa làm trả về. */
    @Transactional
    public GroomLeaveResponse markReturned(Long id, GroomReturnRequest req, AuthUser user) {
        GroomLeaveRequest l = load(id);
        if (user.role() == RoleCode.GROOM) requireOwn(l, user);
        if (l.getStatus() != GroomLeaveStatus.APPROVED) throw ApiException.conflict("Chỉ ghi nhận quay lại cho yêu cầu đã duyệt.");
        LocalDate date = req == null || req.returnDate() == null ? LocalDate.now() : req.returnDate();
        if (date.isBefore(LocalDate.now())) throw ApiException.badRequest("Ngày quay lại không được ở quá khứ.");
        User actor = users.findById(user.id()).orElseThrow();
        for (GroomCoverage c : coverages.findByLeave_IdOrderByIdAsc(l.getId())) {
            if (c.getEndDate() == null || !c.getEndDate().isBefore(date)) assignments.endCoverage(c, date, actor, true);
        }
        l.setStatus(GroomLeaveStatus.ENDED);
        l.setReturnedAt(LocalDateTime.now());
        LocalDate lastDay = date.minusDays(1);
        if (l.getEndDate() == null || l.getEndDate().isAfter(lastDay)) l.setEndDate(lastDay);
        if (user.role() == RoleCode.GROOM) {
            notifications.notifyRole(RoleCode.CLUB_MANAGER, "Groom quay lại làm việc",
                    l.getGroom().getFullName() + " làm lại từ " + date + ".", GroomAssignmentService.managerLink());
        } else {
            notifications.notify(l.getGroom(), "Ghi nhận quay lại làm việc",
                    "Bạn chăm lại các ngựa của mình từ " + date + ".", LINK_GROOM);
        }
        return view(l, false);
    }

    private GroomLeaveRequest load(Long id) {
        return leaves.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy yêu cầu nghỉ."));
    }

    private static void requireOwn(GroomLeaveRequest l, AuthUser user) {
        if (!l.getGroom().getId().equals(user.id())) throw ApiException.notFound("Không tìm thấy yêu cầu nghỉ.");
    }

    private GroomLeaveResponse view(GroomLeaveRequest l, boolean withPlan) {
        List<GroomCoverageResponse> covers = coverages.findByLeave_IdOrderByIdAsc(l.getId()).stream()
                .map(GroomCoverageResponse::from).toList();
        if (!withPlan) return GroomLeaveResponse.from(l, covers, null, null);
        var horsesOfGroom = horses.findPrimaryOfGroom(l.getGroom().getId()).stream()
                .map(GroomWorkloadResponse.HorseBrief::from).toList();
        var candidates = assignments.workload(false).stream()
                .filter(w -> w.active() && !w.groomId().equals(l.getGroom().getId())).toList();
        return GroomLeaveResponse.from(l, covers, horsesOfGroom, candidates);
    }
}
