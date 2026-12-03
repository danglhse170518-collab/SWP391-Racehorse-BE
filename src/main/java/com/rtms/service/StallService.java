package com.rtms.service;

import com.rtms.entity.StableArea;
import com.rtms.entity.User;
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

    /** Groom đang phụ trách ô chuồng trong khu (Flow 04). */
    @Transactional(readOnly = true)
    public List<User> groomsOfArea(Integer areaId) {
        return stallRepository.findGroomsByArea(areaId);
    }
}
