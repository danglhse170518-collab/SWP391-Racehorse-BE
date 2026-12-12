-- MySQL 8.0+. Run after V9, before starting the application.
-- Support both V1 (done_date) and V8 (completed_at) calendars, and columns already added by Hibernate.
DELIMITER $$
CREATE PROCEDURE rtms_v10_veterinary_care()
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'preventive_care' AND column_name = 'status') THEN
        ALTER TABLE preventive_care
            ADD COLUMN status VARCHAR(16) NOT NULL DEFAULT 'SCHEDULED',
            ADD COLUMN repeat_every_days INT NULL,
            ADD COLUMN note VARCHAR(500) NULL,
            ADD COLUMN reminded_at DATETIME(6) NULL,
            ADD COLUMN completed_at DATETIME(6) NULL,
            ADD COLUMN completed_by BIGINT NULL,
            ADD INDEX ix_preventive_care_due (status, due_date),
            ADD CONSTRAINT fk_preventive_care_vet FOREIGN KEY (completed_by) REFERENCES users(id),
            ADD CONSTRAINT ck_preventive_care_status CHECK (status IN ('SCHEDULED', 'COMPLETED', 'CANCELED')),
            ADD CONSTRAINT ck_preventive_care_repeat CHECK (repeat_every_days IS NULL OR repeat_every_days BETWEEN 1 AND 3650);
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
               AND table_name = 'preventive_care' AND column_name = 'done_date') THEN
        UPDATE preventive_care
        SET completed_at = done_date, completed_by = done_by, status = 'COMPLETED'
        WHERE done_date IS NOT NULL AND completed_at IS NULL AND status = 'SCHEDULED';
        UPDATE preventive_care SET note = result_note WHERE note IS NULL AND result_note IS NOT NULL;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'horses' AND column_name = 'treatment_follow_up') THEN
        ALTER TABLE horses ADD COLUMN treatment_follow_up BOOLEAN NULL;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'medical_records' AND column_name = 'prescription') THEN
        ALTER TABLE medical_records ADD COLUMN prescription VARCHAR(2000) NULL;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'medical_records' AND column_name = 'weight_kg') THEN
        ALTER TABLE medical_records ADD COLUMN weight_kg DECIMAL(5,1) NULL;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'medical_records' AND column_name = 'routine_scheduled_for') THEN
        ALTER TABLE medical_records ADD COLUMN routine_scheduled_for DATE NULL, ADD UNIQUE KEY uk_medical_record_horse_routine_date (horse_id, routine_scheduled_for);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'medical_records' AND column_name = 'routine_stall_id') THEN
        ALTER TABLE medical_records ADD COLUMN routine_stall_id INT NULL, ADD FOREIGN KEY (routine_stall_id) REFERENCES stalls(id);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'medical_records' AND column_name = 'recovered') THEN
        ALTER TABLE medical_records ADD COLUMN recovered BOOLEAN NULL;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'medical_records' AND column_name = 'last_vaccination_date') THEN
        ALTER TABLE medical_records ADD COLUMN last_vaccination_date DATE NULL;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'medical_records' AND column_name = 'last_deworming_date') THEN
        ALTER TABLE medical_records ADD COLUMN last_deworming_date DATE NULL;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'medical_records' AND column_name = 'last_farrier_date') THEN
        ALTER TABLE medical_records ADD COLUMN last_farrier_date DATE NULL;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'training_locks' AND column_name = 'recovery_record_id') THEN
        ALTER TABLE training_locks ADD COLUMN recovery_record_id BIGINT NULL, ADD FOREIGN KEY (recovery_record_id) REFERENCES medical_records(id);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'training_locks' AND column_name = 'lift_reason') THEN
        ALTER TABLE training_locks ADD COLUMN lift_reason VARCHAR(500) NULL;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'preventive_care' AND column_name = 'standard_interval') THEN
        ALTER TABLE preventive_care ADD COLUMN standard_interval BOOLEAN NULL;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'preventive_care' AND column_name = 'week_reminded_at') THEN
        ALTER TABLE preventive_care ADD COLUMN week_reminded_at DATETIME(6) NULL;
    END IF;

    -- BR-14: a lifted lock must not reactivate previously blocked workouts.
    UPDATE training_sessions SET status = 'CANCELED'
    WHERE status = 'BLOCKED' AND intensity IN ('MEDIUM', 'HEAVY') AND session_date >= CURRENT_DATE;
END$$
DELIMITER ;
CALL rtms_v10_veterinary_care();
DROP PROCEDURE rtms_v10_veterinary_care;
