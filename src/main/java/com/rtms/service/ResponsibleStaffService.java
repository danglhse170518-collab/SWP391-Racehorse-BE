package com.rtms.service;

import com.rtms.dto.response.StaffWorkloadResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.User;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.PlanStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.TrainingPlanRepository;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * HLV và bác sĩ thú y phụ trách từng ngựa (BR-57): gợi ý người đang phụ trách ít ngựa nhất khi nhận ngựa,
 * Club Manager chọn hoặc đổi người, giáo án đang chạy đi theo HLV mới (BR-39).
 * Chỉ dùng repository để không tạo vòng phụ thuộc với AdmissionService và HorseService.
 */
@Service
@RequiredArgsConstructor
public class ResponsibleStaffService {

    private static final Set<LifeStatus> IN_CARE = EnumSet.of(LifeStatus.ACTIVE, LifeStatus.PENDING_ADMISSION);
    private static final String LINK = "/horses/";

    private final UserRepository userRepository;
    private final HorseRepository horseRepository;
    private final TrainingPlanRepository planRepository;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;
    private final AdmissionSettings settings;
    private final GroomAssignmentService groomAssignments;
    private final org.springframework.context.ApplicationEventPublisher events;

    /** Số ngựa đang phụ trách của từng HLV và bác sĩ đang hoạt động, ít nhất trước (người đầu danh sách là gợi ý). */
    @Transactional(readOnly = true)
    public StaffWorkloadResponse workload() {
        return new StaffWorkloadResponse(load(RoleCode.HEAD_TRAINER, null), load(RoleCode.VETERINARIAN, null),
                load(RoleCode.GROOM, null));
    }

    /**
     * Gán HLV và bác sĩ khi nhận ngựa (horse đã được xếp ô chuồng): dùng người Club Manager chọn, nếu để trống thì
     * chọn người ít ngựa nhất còn dưới giới hạn (BR-57). Trả về các cảnh báo vượt giới hạn.
     * Mọi HLV hoặc mọi Groom đã đủ giới hạn thì không nhận được, hồ sơ phải vào hàng chờ.
     */
    @Transactional
    public List<String> assignOnAdmission(Horse horse, Long trainerId, Long vetId, User manager) {
        List<String> warnings = new java.util.ArrayList<>();
        checkGroom(horse, warnings);
        User trainer = choose(RoleCode.HEAD_TRAINER, trainerId, horse, warnings);
        User vet = choose(RoleCode.VETERINARIAN, vetId, horse, warnings);
        apply(horse, trainer, vet, manager);
        return warnings;
    }

    private void checkGroom(Horse horse, List<String> warnings) {
        User groom = horse.getStall() == null ? null : GroomAssignmentService.primaryOf(horse);
        if (groom == null) {
            warnings.add("Ô chuồng " + (horse.getStall() == null ? "" : horse.getStall().getCode()) + " chưa có Groom phụ trách.");
            return;
        }
        int max = settings.groomMaxHorses();
        if (groomAssignments.loadToday(groom.getId(), horse.getId()) < max) return;
        boolean anyFree = load(RoleCode.GROOM, horse.getId()).stream().anyMatch(s -> !s.full());
        if (!anyFree) {
            throw ApiException.conflict("Mọi Groom đã chăm đủ " + max + " ngựa. Hãy đưa hồ sơ vào hàng chờ (Thiếu nhân sự).");
        }
        warnings.add("Groom " + groom.getFullName() + " đã chăm đủ " + max + " ngựa; nên chọn ô chuồng của Groom khác.");
    }

    private User choose(RoleCode role, Long requestedId, Horse horse, List<String> warnings) {
        List<StaffWorkloadResponse.StaffLoad> loads = load(role, horse.getId());
        String label = role == RoleCode.HEAD_TRAINER ? "HLV" : "Bác sĩ thú y";
        if (requestedId != null) {
            User chosen = staff(requestedId, role);
            loads.stream().filter(s -> s.id().equals(chosen.getId()) && s.full()).findFirst().ifPresent(s ->
                    warnings.add(label + " " + chosen.getFullName() + " đã đạt giới hạn " + s.limit() + " ngựa."));
            return chosen;
        }
        if (loads.isEmpty()) {
            warnings.add("Chưa có " + label + " nào đang làm việc; hãy gán người phụ trách sau.");
            return null;
        }
        var free = loads.stream().filter(s -> !s.full()).findFirst();
        if (free.isPresent()) return userRepository.findById(free.get().id()).orElseThrow();
        if (role == RoleCode.HEAD_TRAINER) {
            throw ApiException.conflict("Mọi HLV đã đạt giới hạn " + loads.get(0).limit()
                    + " ngựa có giáo án. Hãy đưa hồ sơ vào hàng chờ (Thiếu nhân sự).");
        }
        warnings.add("Mọi bác sĩ thú y đã đạt giới hạn " + loads.get(0).limit() + " ngựa; đã chọn người ít ngựa nhất.");
        return userRepository.findById(loads.get(0).id()).orElseThrow();
    }

    /** Club Manager đổi HLV và/hoặc bác sĩ phụ trách một ngựa đang ở trung tâm (để trống = giữ nguyên). */
    @Transactional
    public Horse change(Long horseId, Long trainerId, Long vetId, User manager) {
        if (trainerId == null && vetId == null) {
            throw ApiException.badRequest("Vui lòng chọn HLV hoặc bác sĩ thú y phụ trách.");
        }
        Horse horse = horseRepository.findById(horseId).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        if (!IN_CARE.contains(horse.getLifeStatus())) {
            throw ApiException.conflict("Chỉ đổi người phụ trách cho ngựa đang ở trung tâm hoặc chờ nhập chuồng.");
        }
        User trainer = trainerId != null ? staff(trainerId, RoleCode.HEAD_TRAINER) : horse.getTrainer();
        User vet = vetId != null ? staff(vetId, RoleCode.VETERINARIAN) : horse.getVet();
        apply(horse, trainer, vet, manager);
        return horse;
    }

    /** Vô hiệu hoá HLV: giáo án đang chạy của HLV cũ chuyển sang HLV mới (BR-39). Trả về số giáo án. */
    @Transactional
    public int handOverPlans(Long fromTrainerId, User to) {
        List<TrainingPlan> active = planRepository.findByTrainer_IdAndStatus(fromTrainerId, PlanStatus.ACTIVE);
        active.forEach(p -> p.setTrainer(to));
        return active.size();
    }

    @Transactional(readOnly = true)
    public int activePlansOf(Long trainerId) {
        return (int) planRepository.countByTrainer_IdAndStatus(trainerId, PlanStatus.ACTIVE);
    }

    private void apply(Horse horse, User trainer, User vet, User manager) {
        User oldTrainer = horse.getTrainer();
        User oldVet = horse.getVet();
        horse.setTrainer(trainer);
        horse.setVet(vet);
        if (!same(oldTrainer, trainer)) {
            events.publishEvent(new HorseTrainerChanged(horse.getId(), oldTrainer == null ? null : oldTrainer.getId(),
                    trainer == null ? null : trainer.getId()));
        }
        if (trainer != null && !same(oldTrainer, trainer)) {
            planRepository.findByHorse_IdAndStatus(horse.getId(), PlanStatus.ACTIVE).forEach(p -> p.setTrainer(trainer));
            notificationService.notify(trainer, "Bạn phụ trách huấn luyện ngựa mới",
                    "Bạn được giao phụ trách huấn luyện ngựa " + horse.getName() + ".", LINK + horse.getId());
        }
        if (vet != null && !same(oldVet, vet)) {
            notificationService.notify(vet, "Bạn phụ trách sức khoẻ ngựa mới",
                    "Bạn được giao theo dõi sức khoẻ ngựa " + horse.getName() + ".", LINK + horse.getId());
        }
        if (!same(oldTrainer, trainer) || !same(oldVet, vet)) {
            auditLogService.log(manager, "HORSE_STAFF_ASSIGN", "horses", horse.getId(),
                    "HLV: " + name(oldTrainer) + " -> " + name(trainer) + "; bác sĩ: " + name(oldVet) + " -> " + name(vet));
        }
    }

    /** Tải công việc của từng người, ít ngựa nhất trước; excludeHorseId: không tính ngựa đang được nhận. */
    private List<StaffWorkloadResponse.StaffLoad> load(RoleCode role, Long excludeHorseId) {
        long exclude = excludeHorseId == null ? -1L : excludeHorseId;
        return userRepository.findByRole_CodeAndActiveTrue(role).stream()
                .map(u -> {
                    long horses = switch (role) {
                        case HEAD_TRAINER -> horseRepository.countByTrainer_IdAndLifeStatusIn(u.getId(), IN_CARE);
                        case VETERINARIAN -> horseRepository.countByVet_IdAndLifeStatusIn(u.getId(), IN_CARE);
                        default -> groomAssignments.loadToday(u.getId(), exclude);
                    };
                    long plans = role == RoleCode.HEAD_TRAINER
                            ? planRepository.countByTrainer_IdAndStatus(u.getId(), PlanStatus.ACTIVE) : 0;
                    long measured = role == RoleCode.HEAD_TRAINER ? plans : horses;
                    int limit = switch (role) {
                        case HEAD_TRAINER -> settings.trainerMaxHorses();
                        case VETERINARIAN -> settings.vetMaxHorses();
                        default -> settings.groomMaxHorses();
                    };
                    return new StaffWorkloadResponse.StaffLoad(u.getId(), u.getFullName(), horses, plans, measured,
                            limit, measured >= limit);
                })
                .sorted(Comparator.comparingLong(StaffWorkloadResponse.StaffLoad::horses)
                        .thenComparing(StaffWorkloadResponse.StaffLoad::fullName))
                .toList();
    }

    private User staff(Long id, RoleCode role) {
        User u = userRepository.findById(id).orElseThrow(() -> ApiException.badRequest("Không tìm thấy nhân viên phụ trách."));
        if (!u.isActive() || u.getRole().getCode() != role) {
            throw ApiException.badRequest(u.getFullName() + " không phải " + role.getDisplayName().toLowerCase()
                    + " đang làm việc.");
        }
        return u;
    }

    private static boolean same(User a, User b) {
        return a == null ? b == null : b != null && a.getId().equals(b.getId());
    }

    private static String name(User u) {
        return u == null ? "chưa có" : u.getFullName();
    }
}
