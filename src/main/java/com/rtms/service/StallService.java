package com.rtms.service;

import com.rtms.dto.response.StallResponse;
import com.rtms.entity.StableArea;
import com.rtms.entity.User;
import com.rtms.repository.StableAreaRepository;
import com.rtms.entity.Stall;
import com.rtms.entity.enums.StallStatus;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.StallRepository;
import com.rtms.repository.StallAssignmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class StallService {

    private final StallRepository stallRepository;
    private final StableAreaRepository stableAreaRepository;
    private final HorseRepository horseRepository;
    private final StallAssignmentRepository assignmentRepository;

    @Transactional(readOnly = true)
    public List<StallResponse> available() {
        return stallRepository.findAvailableForAdmission().stream().map(StallResponse::from).toList();
    }

    /** Lấy ô chuồng còn trống để xếp ngựa (BR-11: mỗi ô tối đa một ngựa). */
    @Transactional
    public Stall getFreeStall(Integer id) {
        Stall stall = stallRepository.findForUpdate(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ô chuồng."));
        if (!stall.isActive() || stall.getArea().isMedicineStore()) {
            throw ApiException.badRequest("Ô chuồng " + stall.getCode() + " không dùng để nuôi ngựa.");
        }
        if (stall.getStatus() != StallStatus.AVAILABLE || horseRepository.existsByStall(stall)
                || assignmentRepository.existsByStall_IdAndMovedOutAtIsNull(id)) {
            throw ApiException.conflict("Ô chuồng " + stall.getCode() + " đã có ngựa.");
        }
        return stall;
    }

    /** Giữ chỗ một ô chuồng trống cho hồ sơ đã hẹn ngày đến (BR-54). */
    @Transactional
    public Stall reserve(Integer id) {
        Stall stall = getFreeStall(id);
        stall.setStatus(StallStatus.RESERVED);
        return stall;
    }

    /** Giữ chỗ ô trống đầu tiên hệ thống gợi ý. */
    @Transactional
    public java.util.Optional<Stall> reserveFirstAvailable() {
        return stallRepository.lockAvailableForAdmission(PageRequest.of(0, 1)).stream().findFirst().map(stall -> {
            stall.setStatus(StallStatus.RESERVED);
            return stall;
        });
    }

    /** Ô đã giữ cho hồ sơ: khoá lại và kiểm tra vẫn chưa có ngựa khác. */
    @Transactional
    public Stall takeReserved(Integer id) {
        Stall stall = stallRepository.findForUpdate(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ô chuồng."));
        if (stall.getStatus() != StallStatus.RESERVED || horseRepository.existsByStall(stall)
                || assignmentRepository.existsByStall_IdAndMovedOutAtIsNull(id)) {
            throw ApiException.conflict("Ô chuồng " + stall.getCode() + " không còn được giữ cho hồ sơ này.");
        }
        return stall;
    }

    /** Khu chuồng theo id (Flow 04: kho theo khu). */
    @Transactional(readOnly = true)
    public StableArea getArea(Integer areaId) {
        return stableAreaRepository.findById(areaId)
                .orElseThrow(() -> ApiException.badRequest("Khu chuồng không tồn tại."));
    }

    /** Kho thuốc (BR-44). */
    @Transactional(readOnly = true)
    public StableArea getMedicineStore() {
        return stableAreaRepository.findFirstByMedicineStoreTrue()
                .orElseThrow(() -> ApiException.badRequest("Chưa khai báo kho thuốc."));
    }

    /** Các khu có ô chuồng do Groom phụ trách (Flow 04). */
    @Transactional(readOnly = true)
    public List<Integer> areaIdsOfGroom(Long groomId) {
        // Khu của ô chuồng phụ trách và khu của các ngựa đang chăm hôm nay (gồm ngựa trực thay).
        java.util.Set<Integer> ids = new java.util.LinkedHashSet<>(stallRepository.findAreaIdsByGroom(groomId));
        ids.addAll(GroomAssignmentService.areasCaredToday(groomId));
        return new java.util.ArrayList<>(ids);
    }

    /** Ô chuồng (chưa đóng) do Groom phụ trách (bàn giao khi vô hiệu hoá tài khoản). */
    @Transactional(readOnly = true)
    public List<Stall> stallsOfGroom(Long groomId) {
        return stallRepository.findByGroom_IdAndStatusNotOrderByCode(groomId, StallStatus.CLOSED);
    }

    /** Chuyển mọi ô chuồng của Groom cũ sang Groom mới. Trả về số ô. */
    @Transactional
    public int handOverStalls(Long fromGroomId, User to) {
        List<Stall> stalls = stallsOfGroom(fromGroomId);
        stalls.forEach(s -> s.setGroom(to));
        return stalls.size();
    }

    /** Groom đang phụ trách ô chuồng trong khu (Flow 04). */
    @Transactional(readOnly = true)
    public List<User> groomsOfArea(Integer areaId) {
        return stallRepository.findGroomsByArea(areaId);
    }
}
