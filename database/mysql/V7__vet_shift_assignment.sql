CREATE TABLE vet_shifts (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    vet_id BIGINT NOT NULL,
    shift_date DATE NOT NULL,
    shift_type VARCHAR(16) NOT NULL,
    CONSTRAINT uq_vet_shift UNIQUE (vet_id, shift_date, shift_type),
    CONSTRAINT ck_vet_shift_type CHECK (shift_type IN ('MORNING', 'AFTERNOON')),
    CONSTRAINT fk_vet_shift_user FOREIGN KEY (vet_id) REFERENCES users(id),
    INDEX ix_vet_shift_slot (shift_date, shift_type)
);

CREATE TABLE club_holidays (
    holiday_date DATE NOT NULL PRIMARY KEY,
    name VARCHAR(120) NOT NULL
);

ALTER TABLE horse_admissions
    ADD COLUMN assigned_vet_id BIGINT NULL,
    ADD COLUMN shift_type VARCHAR(16) NULL,
    ADD CONSTRAINT fk_admission_assigned_vet FOREIGN KEY (assigned_vet_id) REFERENCES users(id),
    ADD CONSTRAINT ck_admission_shift_type CHECK (shift_type IN ('MORNING', 'AFTERNOON')),
    ADD INDEX ix_admission_vet_status (assigned_vet_id, status);

-- Preserve the veterinarian of recorded examinations when moving existing databases forward.
UPDATE horse_admissions a
JOIN medical_records m ON m.id = a.exam_record_id
SET a.assigned_vet_id = m.vet_id;
