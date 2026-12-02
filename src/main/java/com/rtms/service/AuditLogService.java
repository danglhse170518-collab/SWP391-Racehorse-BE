package com.rtms.service;

import com.rtms.entity.User;
import com.rtms.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Nhật ký thao tác (audit_logs). Người làm: BE1. Mọi thao tác đổi trạng thái hồ sơ đều gọi log().
 * Tạm thời không làm gì để luồng của người khác không bị chặn.
 */
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;

    /** TODO BE1: lưu AuditLog trong cùng transaction với thao tác (Propagation.MANDATORY). action ví dụ "ADMISSION_SUBMIT". */
    @Transactional
    public void log(User actor, String action, String entity, Long entityId, String details) {
    }
}
