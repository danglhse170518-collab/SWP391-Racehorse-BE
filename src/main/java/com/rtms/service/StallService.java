package com.rtms.service;

import com.rtms.entity.StableArea;
import com.rtms.entity.Stall;
import com.rtms.entity.User;
import com.rtms.entity.enums.StallStatus;
import com.rtms.exception.ApiException;
import com.rtms.repository.StableAreaRepository;
import com.rtms.repository.StallRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class StallService {

    private final StallRepository stallRepository;
    private final StableAreaRepository stableAreaRepository;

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
        return stallRepository.findAreaIdsByGroom(groomId);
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
