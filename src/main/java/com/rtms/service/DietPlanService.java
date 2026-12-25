package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.ApproveDietPlanRequest;
import com.rtms.dto.request.DietItemRequest;
import com.rtms.dto.request.SaveDietPlanRequest;
import com.rtms.dto.response.DietPlanResponse;
import com.rtms.entity.*;
import com.rtms.entity.enums.DietPlanStatus;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.DietPlanRepository;
import com.rtms.repository.UserRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;

/** Khẩu phần: Head Trainer đề xuất, Vet duyệt hoặc trả lại; mỗi ngựa một khẩu phần đang áp dụng (BR-25). */
@Service
@RequiredArgsConstructor
public class DietPlanService {

    private static final String LINK = "/diet-plans/";
    /** Trang đề xuất khẩu phần của HLV trưởng. */
    static final String LINK_PROPOSE = "/training/diet-plans";
    private static final List<DietPlanStatus> OPEN = List.of(DietPlanStatus.PROPOSED, DietPlanStatus.RETURNED);

    private final DietPlanRepository dietPlanRepository;
    private final UserRepository userRepository;
    private final HorseService horseService;
    private final SupplyService supplyService;
    private final NotificationService notificationService;
    private final org.springframework.context.ApplicationEventPublisher events;

    @Transactional
    public DietPlanResponse propose(SaveDietPlanRequest req, AuthUser user) {
        Horse horse = horseService.getById(req.horseId());
        checkHorseCared(horse);
        if (!dietPlanRepository.findByHorse_IdAndStatusIn(horse.getId(), OPEN).isEmpty()) {
            throw ApiException.conflict("Ngựa " + horse.getName()
                    + " đang có khẩu phần chờ duyệt hoặc bị trả lại. Hãy sửa khẩu phần đó thay vì tạo mới.");
        }
        DietPlan plan = DietPlan.builder().horse(horse).proposedBy(userRepository.getReferenceById(user.id()))
                .status(DietPlanStatus.PROPOSED).build();
        setItems(plan, req.items());
        plan = dietPlanRepository.save(plan);
        notifyVets(plan, "Khẩu phần mới chờ duyệt");
        return DietPlanResponse.from(plan);
    }

    /** Sửa khẩu phần đang chờ duyệt hoặc bị trả lại; sau khi sửa thì gửi lại cho Vet. */
    @Transactional
    public DietPlanResponse update(Long id, SaveDietPlanRequest req, AuthUser user) {
        DietPlan plan = getPlan(id);
        if (!plan.getProposedBy().getId().equals(user.id()))
            throw ApiException.forbidden("Chỉ người đề xuất được sửa khẩu phần.");
        if (!OPEN.contains(plan.getStatus())) {
            throw ApiException.conflict("Chỉ sửa được khẩu phần đang chờ duyệt hoặc bị trả lại.");
        }
        if (!plan.getHorse().getId().equals(req.horseId())) {
            throw ApiException.badRequest("Không được đổi ngựa của khẩu phần.");
        }
        checkHorseCared(plan.getHorse());
        boolean wasReturned = plan.getStatus() == DietPlanStatus.RETURNED;
        setItems(plan, req.items());
        plan.setStatus(DietPlanStatus.PROPOSED);
        plan.setProposedBy(userRepository.getReferenceById(user.id()));
        notifyVets(plan, wasReturned ? "Khẩu phần đã sửa, gửi duyệt lại" : "Khẩu phần được cập nhật");
        return DietPlanResponse.from(plan);
    }

    @Transactional
    public DietPlanResponse approve(Long id, ApproveDietPlanRequest req, AuthUser user) {
        DietPlan plan = getPlan(id);
        if (plan.getStatus() != DietPlanStatus.PROPOSED) {
            throw ApiException.conflict("Khẩu phần này không ở trạng thái chờ duyệt.");
        }
        checkHorseCared(plan.getHorse());
        LocalDate today = LocalDate.now();
        LocalDate validFrom = req == null || req.validFrom() == null ? today : req.validFrom();
        if (validFrom.isBefore(today)) {
            throw ApiException.badRequest("Ngày áp dụng không được ở quá khứ.");
        }
        plan.setApprovedBy(userRepository.getReferenceById(user.id()));
        plan.setVetNote(req == null || CareAccess.isBlank(req.note()) ? null : req.note().trim());
        plan.setValidFrom(validFrom);
        // Khẩu phần đã duyệt nhưng chưa áp dụng trước đó bị thay bằng khẩu phần này.
        dietPlanRepository.findByHorse_IdAndStatusIn(plan.getHorse().getId(), List.of(DietPlanStatus.APPROVED))
                .forEach(p -> p.setStatus(DietPlanStatus.CLOSED));
        if (validFrom.isAfter(today)) {
            plan.setStatus(DietPlanStatus.APPROVED);
        } else {
            activate(plan);
        }

        Horse horse = plan.getHorse();
        String content = "Khẩu phần của ngựa " + horse.getName() + " đã được duyệt, áp dụng từ "
                + CareAccess.date(validFrom) + ".";
        notificationService.notify(plan.getProposedBy(), "Khẩu phần đã được duyệt", content, LINK + plan.getId());
        User groom = horse.getStall() == null ? null : GroomAssignmentService.currentGroom(horse, LocalDate.now());
        if (groom != null) {
            notificationService.notify(groom, "Khẩu phần mới", content, "/horses/" + horse.getId() + "/diet");
        }
        if (plan.getStatus() == DietPlanStatus.ACTIVE) events.publishEvent(new DietPlanActivated(horse.getId()));
        return DietPlanResponse.from(plan);
    }

    @Transactional
    public DietPlanResponse returnPlan(Long id, String reason, AuthUser user) {
        DietPlan plan = getPlan(id);
        if (plan.getStatus() != DietPlanStatus.PROPOSED) {
            throw ApiException.conflict("Khẩu phần này không ở trạng thái chờ duyệt.");
        }
        plan.setStatus(DietPlanStatus.RETURNED);
        plan.setVetNote(reason.trim());
        plan.setApprovedBy(userRepository.getReferenceById(user.id()));
        notificationService.notify(plan.getProposedBy(), "Khẩu phần bị trả lại",
                "Khẩu phần của ngựa " + plan.getHorse().getName() + " bị trả lại: " + reason.trim(),
                LINK + plan.getId());
        return DietPlanResponse.from(plan);
    }

    /** Chạy trước khi sinh việc mỗi ngày: khẩu phần đã duyệt đến ngày áp dụng thì thay khẩu phần cũ. */
    @Transactional
    public int activateDue(LocalDate date) {
        List<DietPlan> due = dietPlanRepository.findByStatusAndValidFromLessThanEqual(DietPlanStatus.APPROVED, date);
        due.forEach(this::activate);
        return due.size();
    }

    private void activate(DietPlan plan) {
        dietPlanRepository.findByHorse_IdAndStatusIn(plan.getHorse().getId(), List.of(DietPlanStatus.ACTIVE))
                .forEach(old -> {
                    if (!old.getId().equals(plan.getId())) old.setStatus(DietPlanStatus.CLOSED);
                });
        plan.setStatus(DietPlanStatus.ACTIVE);
    }

    /** Khẩu phần đang áp dụng của ngựa (dùng khi sinh việc cho ăn). */
    @Transactional(readOnly = true)
    public Optional<DietPlan> findActive(Long horseId) {
        return dietPlanRepository.findFirstByHorse_IdAndStatus(horseId, DietPlanStatus.ACTIVE);
    }

    /** Khẩu phần đang áp dụng của mọi ngựa, theo id ngựa (sinh việc hằng ngày, một câu SQL). */
    @Transactional(readOnly = true)
    public Map<Long, DietPlan> activeByHorse() {
        Map<Long, DietPlan> map = new HashMap<>();
        dietPlanRepository.findAllActiveWithItems().forEach(p -> map.putIfAbsent(p.getHorse().getId(), p));
        return map;
    }

    /** Ngựa rời trung tâm: đóng mọi khẩu phần còn mở. */
    @Transactional
    public void closeForDeparture(Horse horse) {
        dietPlanRepository.findByHorse_IdAndStatusIn(horse.getId(), List.of(DietPlanStatus.PROPOSED,
                        DietPlanStatus.RETURNED, DietPlanStatus.APPROVED, DietPlanStatus.ACTIVE))
                .forEach(p -> p.setStatus(DietPlanStatus.CLOSED));
    }

    // ---------- Xem ----------

    @Transactional(readOnly = true)
    public PageResponse<DietPlanResponse> list(DietPlanStatus status, int page, int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        return PageResponse.of(dietPlanRepository.search(status, pageable), DietPlanResponse::summary);
    }

    @Transactional(readOnly = true)
    public DietPlanResponse get(Long id, AuthUser user) {
        DietPlan plan = getPlan(id);
        CareAccess.checkCanViewHorse(plan.getHorse(), user);
        return DietPlanResponse.from(plan);
    }

    @Transactional(readOnly = true)
    public List<DietPlanResponse> byHorse(Long horseId, AuthUser user) {
        Horse horse = horseService.getById(horseId);
        CareAccess.checkCanViewHorse(horse, user);
        return dietPlanRepository.findByHorse_IdOrderByIdDesc(horseId).stream().map(DietPlanResponse::from).toList();
    }

    /** Khẩu phần đang áp dụng theo từng bữa (Groom xem trước khi cho ăn). */
    @Transactional(readOnly = true)
    public DietPlanResponse activeForHorse(Long horseId, AuthUser user) {
        Horse horse = horseService.getById(horseId);
        CareAccess.checkCanViewHorse(horse, user);
        return findActive(horseId).map(DietPlanResponse::from)
                .orElseThrow(() -> ApiException.notFound("Ngựa " + horse.getName() + " chưa có khẩu phần đang áp dụng."));
    }

    // ---------- Nội bộ ----------

    private DietPlan getPlan(Long id) {
        return dietPlanRepository.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy khẩu phần."));
    }

    private void checkHorseCared(Horse horse) {
        if (horse.getLifeStatus() != LifeStatus.ACTIVE || horse.getStall() == null) {
            throw ApiException.badRequest("Ngựa " + horse.getName() + " không còn được chăm sóc tại trung tâm.");
        }
    }

    private void setItems(DietPlan plan, List<DietItemRequest> items) {
        Set<String> seen = new HashSet<>();
        plan.getItems().clear();
        for (DietItemRequest i : items) {
            if (!seen.add(i.meal() + ":" + i.supplyId())) {
                throw ApiException.badRequest("Một món bị nhập hai lần trong cùng một bữa.");
            }
            Supply supply = supplyService.getActiveSupply(i.supplyId(), null);
            if (!supply.getCategory().isEdible()) {
                throw ApiException.badRequest(supply.getName() + " không phải thức ăn hoặc thực phẩm bổ sung.");
            }
            plan.getItems().add(DietItem.builder().dietPlan(plan).meal(i.meal()).supply(supply)
                    .quantity(i.quantity()).build());
        }
    }

    private void notifyVets(DietPlan plan, String title) {
        notificationService.notifyRole(RoleCode.VETERINARIAN, title,
                "Khẩu phần của ngựa " + plan.getHorse().getName() + " cần được duyệt.", LINK + plan.getId());
    }
}
