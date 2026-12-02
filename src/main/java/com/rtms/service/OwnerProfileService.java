package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.OwnerProfileRequest;
import com.rtms.dto.response.OwnerProfileResponse;
import com.rtms.exception.ApiException;
import com.rtms.repository.OwnerProfileRepository;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Flow 01 – bước 3: hồ sơ chủ ngựa (địa chỉ, CCCD / mã số thuế). Người làm: BE1. */
@Service
@RequiredArgsConstructor
public class OwnerProfileService {

    private final OwnerProfileRepository ownerProfileRepository;
    private final UserRepository userRepository;

    /** TODO BE1: trả hồ sơ của chính người đăng nhập (me.id()). */
    @Transactional(readOnly = true)
    public OwnerProfileResponse get(AuthUser me) {
        throw ApiException.todo("BE1", "Xem hồ sơ chủ ngựa");
    }

    /**
     * TODO BE1:
     * - phải có CCCD hoặc mã số thuế → "Vui lòng nhập số CCCD hoặc mã số thuế."
     * - CCCD trùng tài khoản khác → conflict "Số CCCD này đã được dùng cho tài khoản khác."
     */
    @Transactional
    public OwnerProfileResponse update(AuthUser me, OwnerProfileRequest req) {
        throw ApiException.todo("BE1", "Cập nhật hồ sơ chủ ngựa");
    }

    /** TODO BE1: true khi đã có địa chỉ và (CCCD hoặc mã số thuế). BE2 gọi hàm này lúc nộp hồ sơ. */
    @Transactional(readOnly = true)
    public boolean isComplete(Long ownerId) {
        throw ApiException.todo("BE1", "Kiểm tra hồ sơ chủ ngựa đã đủ chưa");
    }
}
