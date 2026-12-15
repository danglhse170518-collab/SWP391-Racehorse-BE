package com.rtms.repository;

import com.rtms.entity.TrainingShiftSlot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;

/** Chỉ dùng câu lệnh native để không giữ bản sao cũ của dòng ca trong persistence context khi nhiều giao dịch tranh nhau. */
public interface TrainingShiftSlotRepository extends JpaRepository<TrainingShiftSlot, Long> {

    /** Giành ca nếu còn trống; đã có người giữ thì bỏ qua (không ném lỗi nên giao dịch không bị đánh dấu rollback). */
    @Modifying
    @Query(value = "insert ignore into training_shift_slots (shift_date, shift_type, trainer_id) "
            + "values (:date, :shift, :trainerId)", nativeQuery = true)
    int claimIfFree(@Param("date") LocalDate date, @Param("shift") String shift, @Param("trainerId") Long trainerId);

    /** Khoá dòng ca và trả id Head Trainer đang giữ; trống nếu ca chưa ai giữ. */
    @Query(value = "select trainer_id from training_shift_slots where shift_date = :date and shift_type = :shift for update",
            nativeQuery = true)
    Optional<Long> lockHolder(@Param("date") LocalDate date, @Param("shift") String shift);

    /** Như {@link #lockHolder} nhưng không khoá: chỉ để đọc người giữ ca. */
    @Query(value = "select trainer_id from training_shift_slots where shift_date = :date and shift_type = :shift",
            nativeQuery = true)
    Optional<Long> lockHolderReadOnly(@Param("date") LocalDate date, @Param("shift") String shift);

    @Modifying
    @Query(value = "delete from training_shift_slots where shift_date = :date and shift_type = :shift", nativeQuery = true)
    int release(@Param("date") LocalDate date, @Param("shift") String shift);
}
