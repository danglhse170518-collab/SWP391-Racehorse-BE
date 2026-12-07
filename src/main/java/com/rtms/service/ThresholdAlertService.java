package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.ThresholdAlertResponse;
import com.rtms.entity.ThresholdAlert;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.ThresholdAlertRepository;
import com.rtms.repository.UserRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/** Flow 02: xem và xử lý cảnh báo chỉ số vượt ngưỡng (BR-17). */
@Service
@RequiredArgsConstructor
public class ThresholdAlertService {

    private final ThresholdAlertRepository alerts;
    private final UserRepository users;

    /** Chưa xử lý lên đầu, mới nhất trước. handled: null = tất cả. */
    @Transactional(readOnly = true)
    public PageResponse<ThresholdAlertResponse> list(Long horseId, Boolean handled, int page, int size) {
        var result = alerts.search(horseId, handled, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
        return PageResponse.of(result, ThresholdAlertResponse::from);
    }

    /** Bác sĩ thú y hoặc Head Trainer phụ trách ngựa đánh dấu đã xử lý; mỗi cảnh báo chỉ xử lý một lần. */
    @Transactional
    public ThresholdAlertResponse handle(Long id, AuthUser user) {
        ThresholdAlert alert = alerts.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy cảnh báo."));
        if (user.role() == RoleCode.HEAD_TRAINER) {
            TrainingAccess.requireResponsibleTrainer(alert.getHorse(), user);
        } else if (user.role() != RoleCode.VETERINARIAN) {
            throw ApiException.forbidden("Chỉ Head Trainer phụ trách hoặc bác sĩ thú y mới xử lý được cảnh báo.");
        }
        if (alert.getHandledAt() != null) {
            throw ApiException.conflict("Cảnh báo này đã được xử lý.");
        }
        alert.setHandledBy(users.getReferenceById(user.id()));
        alert.setHandledAt(LocalDateTime.now());
        return ThresholdAlertResponse.from(alert);
    }
}
