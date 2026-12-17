CREATE TABLE IF NOT EXISTS injury_checks (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    horse_id BIGINT NOT NULL,
    vet_id BIGINT NOT NULL,
    training_lock_id BIGINT NULL,
    checked_at DATETIME(6) NOT NULL,
    appetite VARCHAR(24) NOT NULL,
    behavior VARCHAR(24) NOT NULL,
    injury_site VARCHAR(24) NOT NULL,
    discomfort VARCHAR(24) NOT NULL,
    mobility VARCHAR(24) NOT NULL,
    decision VARCHAR(24) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    INDEX ix_injury_check_horse_time (horse_id, checked_at),
    FOREIGN KEY (horse_id) REFERENCES horses(id),
    FOREIGN KEY (vet_id) REFERENCES users(id),
    FOREIGN KEY (training_lock_id) REFERENCES training_locks(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
