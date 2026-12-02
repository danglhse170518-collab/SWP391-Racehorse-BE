package com.rtms.service;

import com.rtms.dto.request.DossierRequest;
import com.rtms.entity.Horse;
import com.rtms.entity.User;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Hồ sơ ngựa và phả hệ (horses). Người làm: BE2. Các flow sau lấy ngựa qua getById. */
@Service
@RequiredArgsConstructor
public class HorseService {

    private final HorseRepository horseRepository;

    /** TODO BE2: không có → notFound "Không tìm thấy ngựa." */
    @Transactional(readOnly = true)
    public Horse getById(Long id) {
        throw ApiException.todo("BE2", "Lấy ngựa theo id");
    }

    /**
     * TODO BE2 – tạo ngựa PENDING_ADMISSION từ hồ sơ:
     * - ngày sinh không ở tương lai; microchip 15 số, không trùng → conflict "Số microchip ... đã tồn tại."
     * - mã HR-0001… sinh sau khi có id (BR-06)
     * - bố/mẹ: chọn ngựa có sẵn (sireId/damId) hoặc khai ngựa ngoài (external = true, BR-07)
     * - kiểm tra vòng phả hệ: "Ngựa không thể là tổ tiên của chính nó."
     * - lưu danh sách cuộc đua trước (PreviousRaceRecord), giống ngựa HorseBreed, tiền sử bệnh (BR-53)
     */
    @Transactional
    public Horse createPending(User owner, DossierRequest req) {
        throw ApiException.todo("BE2", "Tạo ngựa từ hồ sơ");
    }

    /** TODO BE2: sửa thông tin ngựa khi hồ sơ đang Nháp / Bị trả lại, cùng các kiểm tra như createPending. */
    @Transactional
    public void updatePending(Horse horse, DossierRequest req) {
        throw ApiException.todo("BE2", "Sửa thông tin ngựa");
    }
}
