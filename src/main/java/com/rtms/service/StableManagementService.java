package com.rtms.service;

import com.rtms.entity.Horse;
import com.rtms.entity.StableArea;
import com.rtms.entity.Stall;
import com.rtms.entity.StallAssignment;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.StallStatus;
import com.rtms.exception.ApiException;
import com.rtms.repository.*;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class StableManagementService {
    private final StableAreaRepository areas;
    private final StallRepository stalls;
    private final HorseRepository horses;
    private final UserRepository users;
    private final StallAssignmentRepository assignments;
    private final StallService stallService;
    private final AuditLogService audit;

    public record AreaRequest(@NotBlank @Size(max = 100) String name,
                              @Size(max = 255) String description, @NotNull Boolean quarantine) {}
    public record StallRequest(@NotBlank @Size(max = 20) String code, @NotNull @Positive Integer areaId,
                               @Positive Long groomId) {}
    public record StatusRequest(@NotNull StallStatus status) {}
    public record PlacementRequest(@NotNull @Positive Integer stallId, @NotBlank @Size(max = 200) String reason) {}
    public record AreaView(Integer id, String name, String description, boolean quarantine, boolean medicineStore) {
        static AreaView from(StableArea area) {
            return new AreaView(area.getId(), area.getName(), area.getDescription(), area.isQuarantine(),
                    area.isMedicineStore());
        }
    }
    public record HorseInStall(Long id, String code, String name, com.rtms.entity.enums.HealthStatus healthStatus) {}
    public record StallView(Integer id, String code, AreaView area, StallStatus status, boolean active,
                            Long groomId, String groomName, HorseInStall horse) {}
    public record PlacementView(Long id, Long horseId, Integer stallId, String stallCode, LocalDateTime movedInAt,
                                LocalDateTime movedOutAt, Long movedBy, String reason) {
        static PlacementView from(StallAssignment placement) {
            var stall = placement.getStall();
            var actor = placement.getMovedBy();
            return new PlacementView(placement.getId(), placement.getHorse().getId(),
                    stall == null ? null : stall.getId(), stall == null ? null : stall.getCode(),
                    placement.getMovedInAt(), placement.getMovedOutAt(), actor == null ? null : actor.getId(),
                    placement.getReason());
        }
    }

    @Transactional(readOnly = true)
    public List<AreaView> listAreas() {
        return areas.findAll(org.springframework.data.domain.Sort.by("name")).stream().map(AreaView::from).toList();
    }

    public AreaView saveArea(Integer id, AreaRequest request, Long actorId) {
        StableArea area = id == null ? new StableArea() : stallService.getArea(id);
        String name = request.name().trim();
        if (areas.findByName(name).filter(existing -> !existing.getId().equals(id)).isPresent()) {
            throw ApiException.conflict("Tên khu chuồng đã tồn tại.");
        }
        if (area.isMedicineStore() && request.quarantine()) {
            throw ApiException.badRequest("Kho thuốc không thể là khu cách ly.");
        }
        area.setName(name);
        area.setDescription(request.description());
        area.setQuarantine(request.quarantine());
        areas.saveAndFlush(area);
        audit.log(users.getReferenceById(actorId), "STABLE_AREA_SAVE", "stable_areas", area.getId().longValue(), name);
        return AreaView.from(area);
    }

    @Transactional(readOnly = true)
    public List<StallView> board(Integer areaId) {
        List<Stall> result = stalls.findForManagement(areaId);
        if (result.isEmpty()) return List.of();
        Map<Integer, Horse> occupants = horses.findByStall_IdInAndDeletedFalse(
                result.stream().map(Stall::getId).toList()).stream()
                .collect(Collectors.toMap(h -> h.getStall().getId(), h -> h));
        return result.stream().map(stall -> view(stall, occupants.get(stall.getId()))).toList();
    }

    public StallView saveStall(Integer id, StallRequest request, Long actorId) {
        Stall stall = id == null ? new Stall() : lockStall(id);
        String code = request.code().trim();
        if (stalls.findByCode(code).filter(existing -> !existing.getId().equals(id)).isPresent()) {
            throw ApiException.conflict("Mã ô chuồng đã tồn tại.");
        }
        if (id != null && !stall.getArea().getId().equals(request.areaId())) requireEmpty(stall);
        StableArea area = stallService.getArea(request.areaId());
        if (area.isMedicineStore()) throw ApiException.badRequest("Không thể đặt ô chuồng trong kho thuốc.");
        stall.setArea(area);
        stall.setCode(code);
        stall.setGroom(request.groomId() == null ? null : users.findById(request.groomId())
                .filter(u -> u.isActive() && u.getRole().getCode() == RoleCode.GROOM)
                .orElseThrow(() -> ApiException.badRequest("Cần chọn nhân viên chăm sóc đang hoạt động.")));
        stalls.saveAndFlush(stall);
        audit.log(users.getReferenceById(actorId), "STALL_SAVE", "stalls", stall.getId().longValue(), code);
        return view(stall, horses.findFirstByStall_IdAndDeletedFalse(stall.getId()).orElse(null));
    }

    public StallView changeStatus(Integer id, StallStatus status, Long actorId) {
        if (status == StallStatus.RESERVED || status == StallStatus.OCCUPIED) {
            throw ApiException.badRequest("Trạng thái giữ chỗ và có ngựa được cập nhật qua nghiệp vụ xếp chuồng.");
        }
        Stall stall = lockStall(id);
        requireEmpty(stall);
        stall.setStatus(status);
        stall.setActive(status != StallStatus.CLOSED);
        audit.log(users.getReferenceById(actorId), "STALL_STATUS", "stalls", id.longValue(), status.name());
        return view(stall, null);
    }

    public PlacementView place(Long horseId, PlacementRequest request, Long actorId) {
        Horse horse = horses.findForUpdate(horseId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        if (horse.getLifeStatus() != LifeStatus.ACTIVE) {
            throw ApiException.conflict("Chỉ xếp hoặc chuyển ô cho ngựa đã nhập chuồng.");
        }
        Stall previous = horse.getStall();
        if (previous != null && previous.getId().equals(request.stallId())) {
            throw ApiException.conflict("Ngựa đang ở ô chuồng này.");
        }
        if (previous != null && previous.getId() < request.stallId()) lockStall(previous.getId());
        Stall target = stallService.getFreeStall(request.stallId());
        if (previous != null && previous.getId() > target.getId()) lockStall(previous.getId());

        var actor = users.getReferenceById(actorId);
        LocalDateTime now = LocalDateTime.now();
        var current = assignments.findByHorse_IdAndMovedOutAtIsNull(horseId);
        if (current.stream().anyMatch(entry -> previous == null || entry.getStall() == null
                || !previous.getId().equals(entry.getStall().getId()))) {
            throw ApiException.conflict("Lịch sử ô đang ở không khớp với hồ sơ ngựa.");
        }
        current.forEach(entry -> entry.setMovedOutAt(now));
        if (previous != null && previous.getStatus() == StallStatus.OCCUPIED) {
            previous.setStatus(StallStatus.AVAILABLE);
        }
        horse.setStall(target);
        target.setStatus(StallStatus.OCCUPIED);
        var entry = assignments.save(StallAssignment.builder().horse(horse).stall(target).movedInAt(now)
                .movedBy(actor).reason(request.reason().trim()).build());
        audit.log(actor, "STALL_PLACE_HORSE", "horses", horseId, "Xếp vào ô " + target.getCode() + ". " + entry.getReason());
        return PlacementView.from(entry);
    }

    @Transactional(readOnly = true)
    public List<PlacementView> history(Long horseId) {
        horses.findById(horseId).filter(horse -> !horse.isDeleted())
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        return assignments.findByHorse_IdOrderByMovedInAtDescIdDesc(horseId).stream().map(PlacementView::from).toList();
    }

    private Stall lockStall(Integer id) {
        return stalls.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy ô chuồng."));
    }

    private void requireEmpty(Stall stall) {
        if (stall.getStatus() == StallStatus.RESERVED || stall.getStatus() == StallStatus.OCCUPIED
                || horses.existsByStall(stall) || assignments.existsByStall_IdAndMovedOutAtIsNull(stall.getId())) {
            throw ApiException.conflict("Ô chuồng đang có ngựa hoặc đang được giữ chỗ.");
        }
    }

    private StallView view(Stall stall, Horse horse) {
        var groom = stall.getGroom();
        return new StallView(stall.getId(), stall.getCode(), AreaView.from(stall.getArea()), stall.getStatus(),
                stall.isActive(), groom == null ? null : groom.getId(), groom == null ? null : groom.getFullName(),
                horse == null ? null : new HorseInStall(horse.getId(), horse.getCode(), horse.getName(), horse.getHealthStatus()));
    }
}
