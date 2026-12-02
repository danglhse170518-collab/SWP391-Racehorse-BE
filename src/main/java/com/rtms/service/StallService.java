package com.rtms.service;

import com.rtms.dto.response.StallResponse;
import com.rtms.entity.Stall;
import com.rtms.exception.ApiException;
import com.rtms.repository.StallRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Ô chuồng (stalls). Người làm: BE3. Ô chuồng mẫu A-01..B-05 có sẵn khi app.seed.demo-data = true. */
@Service
@RequiredArgsConstructor
public class StallService {

    private final StallRepository stallRepository;

    /** TODO BE3: ô đang hoạt động và chưa có ngựa, kèm khu và người chăm ngựa. */
    @Transactional(readOnly = true)
    public List<StallResponse> available() {
        throw ApiException.todo("BE3", "Ô chuồng còn trống");
    }

    /** TODO BE3: notFound "Không tìm thấy ô chuồng."; ô đang có ngựa hoặc ngưng dùng → báo lỗi (BR-11). */
    @Transactional(readOnly = true)
    public Stall getFreeStall(Integer id) {
        throw ApiException.todo("BE3", "Lấy ô chuồng trống");
    }
}
