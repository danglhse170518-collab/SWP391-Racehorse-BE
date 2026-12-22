ALTER TABLE horse_admissions
    ADD COLUMN commitment_version VARCHAR(32) NULL,
    ADD COLUMN commitment_confirmed_by BIGINT NULL,
    ADD COLUMN commitment_confirmed_at DATETIME(6) NULL;
