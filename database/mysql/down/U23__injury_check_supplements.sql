-- Do not discard the schedule dates of recorded supplements.
-- Only roll back before any supplemental checks have been submitted.
ALTER TABLE injury_checks
    DROP INDEX ix_injury_check_supplement,
    DROP COLUMN supplement_shift,
    DROP COLUMN supplement_date;
