-- Flow 02: đặt buổi tập theo ca (sáng 08:00-12:00, chiều 13:00-17:00), một Head Trainer giữ ca, tối đa 3 ngựa.
-- Cột mới đều nullable để giữ buổi cũ (chưa có ca). Một database tạo trước đó nhận cột và bảng này từ Hibernate
-- ddl-auto=update (xem CONTRIBUTING 6a).
ALTER TABLE training_sessions ADD COLUMN shift VARCHAR(20) NULL AFTER end_time;
ALTER TABLE training_sessions ADD COLUMN canceled_by BIGINT NULL AFTER cancel_reason;
ALTER TABLE training_sessions ADD COLUMN canceled_at DATETIME NULL AFTER canceled_by;

CREATE TABLE training_shift_slots (
    id BIGINT NOT NULL AUTO_INCREMENT,
    shift_date DATE NOT NULL,
    shift_type VARCHAR(20) NOT NULL,
    trainer_id BIGINT NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_training_shift_slots UNIQUE (shift_date, shift_type),
    CONSTRAINT fk_training_shift_slots_trainer FOREIGN KEY (trainer_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
-- Sức chứa mỗi ca lấy từ system_settings 'training.max_horses_per_shift', mặc định 3 khi chưa có dòng.
