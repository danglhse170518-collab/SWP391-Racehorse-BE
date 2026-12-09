CREATE TABLE preventive_care (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    horse_id BIGINT NOT NULL,
    care_type VARCHAR(16) NOT NULL,
    status VARCHAR(16) NOT NULL,
    due_date DATE NOT NULL,
    repeat_every_days INT NULL,
    note VARCHAR(500) NULL,
    reminded_at DATETIME(6) NULL,
    completed_at DATETIME(6) NULL,
    completed_by BIGINT NULL,
    INDEX ix_preventive_care_due (status, due_date),
    CONSTRAINT fk_preventive_care_horse FOREIGN KEY (horse_id) REFERENCES horses(id),
    CONSTRAINT fk_preventive_care_vet FOREIGN KEY (completed_by) REFERENCES users(id),
    CONSTRAINT ck_preventive_care_type CHECK (care_type IN ('VACCINATION', 'DEWORMING', 'FARRIER')),
    CONSTRAINT ck_preventive_care_status CHECK (status IN ('SCHEDULED', 'COMPLETED', 'CANCELED')),
    CONSTRAINT ck_preventive_care_repeat CHECK (repeat_every_days IS NULL OR repeat_every_days BETWEEN 1 AND 3650)
);
