package com.rtms.config.security;

import com.rtms.config.AppProperties;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thu hồi mọi token của một tài khoản (đặt lại mật khẩu, vô hiệu hoá): token cấp trước mốc thời gian bị từ chối.
 * Giữ trong bộ nhớ để JwtAuthFilter không phải đọc DB mỗi request; mốc gốc lưu ở users.tokens_valid_after
 * và được nạp lại khi khởi động. Chỉ giữ mốc trong khoảng sống của token (sau đó token cũ đã tự hết hạn).
 * Lưu ý: như TokenBlacklist, không chia sẻ giữa nhiều instance.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AccountRevocations {

    private final UserRepository userRepository;
    private final AppProperties props;
    private final Map<Long, Instant> validAfter = new ConcurrentHashMap<>();

    /** Token của userId cấp trước at bị từ chối; nếu đang trong transaction thì chỉ áp dụng sau khi commit. */
    public void revokeAll(Long userId, LocalDateTime at) {
        Instant instant = at.atZone(ZoneId.systemDefault()).toInstant();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    put(userId, instant);
                }
            });
        } else {
            put(userId, instant);
        }
    }

    public boolean isRevoked(Long userId, Instant issuedAt) {
        Instant after = validAfter.get(userId);
        return after != null && issuedAt.isBefore(after);
    }

    private void put(Long userId, Instant instant) {
        validAfter.merge(userId, instant, (a, b) -> a.isAfter(b) ? a : b);
    }

    @EventListener(ApplicationReadyEvent.class)
    void loadFromDatabase() {
        LocalDateTime since = LocalDateTime.now().minusMinutes(props.jwt().expirationMinutes());
        userRepository.findTokenRevocationsSince(since).forEach(r -> put(r.getId(),
                r.getTokensValidAfter().atZone(ZoneId.systemDefault()).toInstant()));
        if (!validAfter.isEmpty()) log.info("Loaded {} account token revocations", validAfter.size());
    }

    @Scheduled(fixedDelay = 10 * 60 * 1000)
    void purgeExpired() {
        Instant limit = Instant.now().minus(props.jwt().expirationMinutes(), ChronoUnit.MINUTES);
        validAfter.values().removeIf(i -> i.isBefore(limit));
    }
}
