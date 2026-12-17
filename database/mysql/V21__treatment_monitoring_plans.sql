CREATE TABLE IF NOT EXISTS treatment_monitoring_plans (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    record_id BIGINT NOT NULL UNIQUE,
    mode VARCHAR(16) NOT NULL,
    start_date DATE NULL,
    end_date DATE NULL,
    interval_days INT NULL,
    shift_type VARCHAR(16) NULL,
    stage VARCHAR(100) NULL,
    note VARCHAR(500) NULL,
    FOREIGN KEY (record_id) REFERENCES medical_records(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
