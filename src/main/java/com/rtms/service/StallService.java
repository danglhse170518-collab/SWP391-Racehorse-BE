package com.rtms.service;

import com.rtms.dto.response.StallResponse;
import com.rtms.entity.Stall;
import com.rtms.entity.enums.StallStatus;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.StallRepository;
import com.rtms.repository.StallAssignmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class StallService {

    private final StallRepository stallRepository;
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
}
