package com.rtms.service;

import com.rtms.entity.AuditLog;
import com.rtms.entity.User;
import com.rtms.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/** Ghi audit log trong cùng transaction với thao tác (BR-33). */
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public void log(User actor, String action, String entity, Long entityId, String details) {
        auditLogRepository.save(AuditLog.builder()
                .user(actor).action(action).entity(entity).entityId(entityId).details(details)
                .createdAt(LocalDateTime.now()).build());
    }
}
