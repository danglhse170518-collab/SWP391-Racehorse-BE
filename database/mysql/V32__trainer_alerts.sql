-- Existing automatic alerts retain a NULL creator.
ALTER TABLE threshold_alerts ADD COLUMN created_by BIGINT NULL,
  ADD CONSTRAINT fk_threshold_alerts_created_by FOREIGN KEY (created_by) REFERENCES users(id);
