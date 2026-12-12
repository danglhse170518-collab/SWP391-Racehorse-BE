package com.rtms.service;

import com.rtms.entity.Horse;
import com.rtms.entity.TrainingLock;
import com.rtms.repository.TrainingLockRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Đọc trạng thái khoá huấn luyện cho Flow 02 (BR-14, BR-61). API đặt và gỡ khoá do Flow 03 bổ sung vào service này;
 * khi đặt khoá, Flow 03 gọi {@link TrainingSessionService#cancelDemandingSessions(Long, String)}.
 */
@Service
@RequiredArgsConstructor
public class TrainingLockService {

    private final TrainingLockRepository locks;

    /** Đang bị khoá: cờ trên ngựa hoặc còn một bản ghi khoá chưa gỡ. */
    @Transactional(readOnly = true)
    public boolean isLocked(Horse horse) {
        return horse.isTrainingLocked() || locks.existsByHorse_IdAndLiftedAtIsNull(horse.getId());
    }

    /** Id mọi ngựa đang có bản ghi khoá chưa gỡ (cho job quét hàng loạt). */
    @Transactional(readOnly = true)
    public java.util.List<Long> openLockedHorseIds() {
        return locks.openLockedHorseIds();
    }

    /** Thời điểm gỡ khoá gần nhất của ngựa (trống nếu chưa từng bị khoá hoặc đang khoá). */
    @Transactional(readOnly = true)
    public Optional<LocalDateTime> lastLiftedAt(Long horseId) {
        return locks.findFirstByHorse_IdAndLiftedAtIsNotNullOrderByLiftedAtDescIdDesc(horseId)
                .map(TrainingLock::getLiftedAt);
    }
}
