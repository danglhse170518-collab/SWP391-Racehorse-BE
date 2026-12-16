ALTER TABLE horse_admissions
    ADD COLUMN reschedule_request_reason VARCHAR(500) NULL,
    ADD COLUMN reschedule_requested_at DATETIME(6) NULL,
    ADD COLUMN reschedule_request_status VARCHAR(16) NULL,
    ADD COLUMN reschedule_resolved_at DATETIME(6) NULL,
    ADD COLUMN reschedule_resolution_reason VARCHAR(500) NULL,
    ADD CONSTRAINT ck_admission_reschedule_status
        CHECK (reschedule_request_status IN ('PENDING', 'APPROVED', 'DECLINED', 'CLOSED'));
