package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.ThresholdAlertResponse;
import com.rtms.entity.ThresholdAlert;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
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
    private final EntityManager em;

    private ThresholdAlert lock(Long id) {
        var alert = em.find(ThresholdAlert.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (alert == null) throw ApiException.notFound("Không tìm thấy cảnh báo.");
        return alert;
    }

    /** Chưa xử lý lên đầu, mới nhất trước. handled: null = tất cả. */
    @Transactional(readOnly = true)
    public PageResponse<ThresholdAlertResponse> list(Long horseId, Boolean handled, int page, int size, AuthUser user) {
        Long trainerId = user.role() == RoleCode.HEAD_TRAINER ? user.id() : null;
        var result = alerts.search(horseId, handled, trainerId, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
        return PageResponse.of(result, ThresholdAlertResponse::from);
    }

    /** Chỉ bác sĩ thú y được đánh dấu đã xử lý, mỗi cảnh báo một lần. */
    @Transactional
    public ThresholdAlertResponse handle(Long id, AuthUser user) {
        if (user.role() != RoleCode.VETERINARIAN) {
            throw ApiException.forbidden("Chỉ bác sĩ thú y mới được xử lý cảnh báo.");
        }
        ThresholdAlert alert = lock(id);
        if (alert.getHandledAt() != null) {
            throw ApiException.conflict("Cảnh báo này đã được xử lý.");
        }
        alert.setHandledBy(users.getReferenceById(user.id()));
        alert.setHandledAt(LocalDateTime.now());
        return ThresholdAlertResponse.from(alert);
    }
}
