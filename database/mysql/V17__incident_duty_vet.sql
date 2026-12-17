ALTER TABLE incidents ADD COLUMN duty_vet_id BIGINT NULL,
    ADD INDEX ix_incidents_duty_time (duty_vet_id, reported_at),
    ADD CONSTRAINT fk_incidents_duty_vet FOREIGN KEY (duty_vet_id) REFERENCES users(id);
UPDATE system_settings SET setting_value = '5' WHERE setting_key = 'vet.max_horses' AND setting_value = '40';
