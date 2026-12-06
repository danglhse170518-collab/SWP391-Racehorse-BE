package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.OwnerProfileRequest;
import com.rtms.dto.response.OwnerProfileResponse;
import com.rtms.entity.OwnerProfile;
import com.rtms.entity.User;
import com.rtms.exception.ApiException;
import com.rtms.repository.OwnerProfileRepository;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Hồ sơ chủ ngựa: địa chỉ, CCCD hoặc mã số thuế – in trên hoá đơn (BR-37). */
@Service
@RequiredArgsConstructor
public class OwnerProfileService {

    private final OwnerProfileRepository profileRepository;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public OwnerProfileResponse get(AuthUser me) {
        User user = userRepository.findById(me.id()).orElseThrow();
        return OwnerProfileResponse.from(user, profileRepository.findById(me.id()).orElse(null));
    }

    @Transactional
    public OwnerProfileResponse update(AuthUser me, OwnerProfileRequest req) {
        String citizenId = blankToNull(req.citizenId());
        String taxCode = blankToNull(req.taxCode());
        if (citizenId == null && taxCode == null) {
            throw ApiException.badRequest("Vui lòng nhập số CCCD hoặc mã số thuế.");
        }
        if (citizenId != null && profileRepository.existsByCitizenIdAndUserIdNot(citizenId, me.id())) {
            throw ApiException.conflict("Số CCCD này đã được dùng cho tài khoản khác.");
        }
        User user = userRepository.findById(me.id()).orElseThrow();
        OwnerProfile profile = profileRepository.findById(me.id())
                .orElseGet(() -> OwnerProfile.builder().user(user).build());
        profile.setAddress(req.address().trim());
        profile.setCitizenId(citizenId);
        profile.setTaxCode(taxCode);
        return OwnerProfileResponse.from(user, profileRepository.save(profile));
    }

    /** Chủ ngựa đã điền đủ thông tin để nộp hồ sơ ngựa chưa. */
    @Transactional(readOnly = true)
    public boolean isComplete(Long ownerId) {
        return profileRepository.findById(ownerId).map(OwnerProfile::isComplete).orElse(false);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
