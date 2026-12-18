-- Existing records continue to use checked_at as their date and shift.
ALTER TABLE injury_checks
    ADD COLUMN supplement_date DATE NULL,
    ADD COLUMN supplement_shift VARCHAR(16) NULL,
    ADD INDEX ix_injury_check_supplement (horse_id, supplement_date);
