package com.rtms.service;

import com.rtms.entity.Horse;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.User;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.entity.enums.ShiftType;
import com.rtms.exception.ApiException;
import com.rtms.repository.TrainingShiftSlotRepository;
import com.rtms.repository.TrainingSessionRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Giữ ca và đếm chỗ (training_shift_slots). Một ca của một ngày có một Head Trainer giữ, tối đa N ngựa (mặc định 3).
 * Người gọi đã khoá dòng ngựa; ở đây khoá dòng ca. Thứ tự khoá luôn là ngựa trước, ca sau; dời sang ca khác thì khoá hai ca
 * theo (ngày, ca) tăng dần để hai yêu cầu ngược chiều không chờ nhau.
 */
@Service
@RequiredArgsConstructor
public class TrainingShiftService {

    /** Chỉ buổi còn hiệu lực chiếm chỗ; Huỷ và Bỏ lỡ không chiếm. */
    static final Set<SessionStatus> OCCUPYING = EnumSet.of(SessionStatus.PLANNED, SessionStatus.BLOCKED,
            SessionStatus.IN_PROGRESS, SessionStatus.DONE);

    private final TrainingShiftSlotRepository slots;
    private final TrainingSessionRepository sessions;
    private final TrainingSettings settings;
    private final EntityManager entityManager;

    /** Ca của một buổi: ca đã đặt, hoặc suy từ giờ bắt đầu với buổi cũ; null khi buổi cũ không có giờ. */
    static ShiftType shiftOf(TrainingSession s) {
        if (s.getShift() != null) return s.getShift();
        return s.getStartTime() == null ? null : ShiftType.of(s.getStartTime());
    }

    /**
     * Giành hoặc xác nhận ca cho {@code holder}, rồi kiểm tra còn chỗ. Ném SHIFT_HELD khi người khác giữ,
     * SHIFT_FULL khi đủ ngựa. {@code excludeSessionId} là buổi đang sửa (không tính vào chỗ đã dùng).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void claim(LocalDate date, ShiftType shift, User holder, Long excludeSessionId) {
        List<TrainingSession> active = activeIn(date, shift, excludeSessionId);
        Long legacyHolder = active.stream().filter(s -> s.getShift() == null)
                .min(java.util.Comparator.comparing(TrainingSession::getId))
                .map(s -> s.getPlan().getHorse().getTrainer() == null ? null : s.getPlan().getHorse().getTrainer().getId())
                .orElse(null);
        // Buổi cũ chưa có dòng ca: kiểm tra trước để không giành ca rồi mới từ chối.
        if (legacyHolder != null && !legacyHolder.equals(holder.getId())) throw held(date, shift);
        slots.claimIfFree(date, shift.name(), holder.getId());
        Long current = slots.lockHolder(date, shift.name()).orElse(null);
        if (current != null && !current.equals(holder.getId())) throw held(date, shift);
        // Đếm lại sau khi đã khoá dòng ca, bằng đọc có khoá để thấy cả buổi vừa được giao dịch khác ghi xong.
        entityManager.flush();
        active = sessions.findOccupyingForUpdate(date, OCCUPYING).stream()
                .filter(s -> shift == shiftOf(s))
                .filter(s -> excludeSessionId == null || !excludeSessionId.equals(s.getId()))
                .toList();
        int capacity = settings.maxHorsesPerShift();
        if (active.size() >= capacity) {
            throw ApiException.conflict("SHIFT_FULL", "Ca " + label(shift) + " ngày " + TrainingAccess.date(date)
                    + " đã đủ " + capacity + " ngựa.");
        }
    }

    private static ApiException held(LocalDate date, ShiftType shift) {
        return ApiException.conflict("SHIFT_HELD", "Ca " + label(shift) + " ngày " + TrainingAccess.date(date)
                + " đã có Head Trainer khác giữ, bạn không thể đặt thêm ngựa vào ca này.");
    }

    /** Khoá dòng ca (nếu có) mà không giành ca: dùng cho ca cũ khi dời, để giữ thứ tự khoá. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lock(LocalDate date, ShiftType shift) {
        slots.lockHolder(date, shift.name());
    }

    /** Trả ca khi không còn buổi hiệu lực nào trong đó. Gọi sau mọi thao tác làm giảm số buổi của ca. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void releaseIfEmpty(LocalDate date, ShiftType shift) {
        if (shift == null) return;
        entityManager.flush();
        if (activeIn(date, shift, null).isEmpty()) {
            slots.release(date, shift.name());
        }
    }

    /** Người đang giữ ca (dòng ca; nếu chưa có thì Head Trainer của buổi cũ sớm nhất trong ca). */
    @Transactional(readOnly = true)
    public Optional<Long> holderOf(LocalDate date, ShiftType shift) {
        entityManager.flush();
        Optional<Long> row = slots.lockHolderReadOnly(date, shift.name());
        if (row.isPresent()) return row;
        return activeIn(date, shift, null).stream().filter(s -> s.getShift() == null)
                .min(java.util.Comparator.comparing(TrainingSession::getId))
                .map(s -> s.getPlan().getHorse().getTrainer()).map(User::getId);
    }

    /** Buổi còn hiệu lực trong một ca của một ngày, kể cả buổi cũ chưa có ca (suy từ giờ bắt đầu). */
    List<TrainingSession> activeIn(LocalDate date, ShiftType shift, Long excludeSessionId) {
        entityManager.flush();
        return sessions.findOccupying(date, OCCUPYING).stream()
                .filter(s -> shift == shiftOf(s))
                .filter(s -> excludeSessionId == null || !excludeSessionId.equals(s.getId()))
                .toList();
    }

    /**
     * Groom đã có buổi còn hiệu lực (kể cả Tạm chặn) trong ca của ngày đó chưa. Đọc có khoá để thấy buổi giao dịch khác vừa
     * ghi xong (REPEATABLE READ); người gọi đã giữ khoá ca nên hai yêu cầu cùng giao một Groom xếp hàng.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    boolean groomHasSession(Long groomId, LocalDate date, ShiftType shift, Long excludeSessionId) {
        entityManager.flush();
        return sessions.findOccupyingForUpdate(date, OCCUPYING).stream()
                .filter(s -> shift == shiftOf(s))
                .filter(s -> excludeSessionId == null || !excludeSessionId.equals(s.getId()))
                .anyMatch(s -> s.getGroom() != null && groomId.equals(s.getGroom().getId()));
    }

    /** Buổi còn hiệu lực của một ngựa trong một ca của một ngày. */
    boolean horseHasSession(Horse horse, LocalDate date, ShiftType shift, Long excludeSessionId) {
        return activeIn(date, shift, excludeSessionId).stream()
                .anyMatch(s -> s.getPlan().getHorse().getId().equals(horse.getId()));
    }

    static String label(ShiftType shift) {
        return shift == ShiftType.MORNING ? "sáng" : "chiều";
    }
}
