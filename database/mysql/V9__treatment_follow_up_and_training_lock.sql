ALTER TABLE medical_records ADD COLUMN follow_up_date DATE NULL;

ALTER TABLE training_sessions
    DROP CHECK ck_training_sessions_4,
    ADD CONSTRAINT ck_training_sessions_4
        CHECK (status IN ('PLANNED', 'BLOCKED', 'IN_PROGRESS', 'DONE', 'CANCELED', 'MISSED'));
