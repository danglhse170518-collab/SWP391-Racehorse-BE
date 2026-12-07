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

    /** Số ngựa đang phụ trách của từng HLV và bác sĩ đang hoạt động, ít nhất trước (người đầu danh sách là gợi ý). */
    @Transactional(readOnly = true)
    public StaffWorkloadResponse workload() {
        return new StaffWorkloadResponse(load(RoleCode.HEAD_TRAINER), load(RoleCode.VETERINARIAN));
    }

    /**
     * Gán HLV và bác sĩ khi nhận ngựa: dùng người Club Manager chọn, nếu để trống thì chọn người đang phụ trách
     * ít ngựa nhất. Không có ai đang hoạt động thì để trống, Club Manager gán sau.
     */
    @Transactional
    public void assignOnAdmission(Horse horse, Long trainerId, Long vetId, User manager) {
        User trainer = trainerId != null ? staff(trainerId, RoleCode.HEAD_TRAINER) : leastLoaded(RoleCode.HEAD_TRAINER);
        User vet = vetId != null ? staff(vetId, RoleCode.VETERINARIAN) : leastLoaded(RoleCode.VETERINARIAN);
        apply(horse, trainer, vet, manager);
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

    private List<StaffWorkloadResponse.StaffLoad> load(RoleCode role) {
        return userRepository.findByRole_CodeAndActiveTrue(role).stream()
                .map(u -> new StaffWorkloadResponse.StaffLoad(u.getId(), u.getFullName(), horsesOf(u, role),
                        role == RoleCode.HEAD_TRAINER ? planRepository.countByTrainer_IdAndStatus(u.getId(), PlanStatus.ACTIVE) : 0))
                .sorted(Comparator.comparingLong(StaffWorkloadResponse.StaffLoad::horses)
                        .thenComparing(StaffWorkloadResponse.StaffLoad::fullName))
                .toList();
    }

    private long horsesOf(User u, RoleCode role) {
        return role == RoleCode.HEAD_TRAINER ? horseRepository.countByTrainer_IdAndLifeStatusIn(u.getId(), IN_CARE)
                : horseRepository.countByVet_IdAndLifeStatusIn(u.getId(), IN_CARE);
    }

    private User leastLoaded(RoleCode role) {
        return load(role).stream().findFirst().flatMap(s -> userRepository.findById(s.id())).orElse(null);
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
