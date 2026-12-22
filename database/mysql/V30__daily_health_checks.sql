CREATE TABLE IF NOT EXISTS medical_record_groom_items (
    record_id BIGINT NOT NULL,
    item_position INT NOT NULL,
    item_label VARCHAR(120) NOT NULL,
    PRIMARY KEY (record_id, item_position),
    CONSTRAINT fk_groom_items_record FOREIGN KEY (record_id) REFERENCES medical_records(id)
) CHARACTER SET utf8mb4;

CREATE TABLE IF NOT EXISTS daily_health_checks (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    horse_id BIGINT NOT NULL,
    groom_id BIGINT NOT NULL,
    check_date DATE NOT NULL,
    checked_at DATETIME(6) NOT NULL,
    record_id BIGINT NULL,
    incident_id BIGINT NULL,
    CONSTRAINT uk_daily_health_horse_date UNIQUE (horse_id, check_date),
    INDEX ix_daily_health_groom_date (groom_id, check_date),
    CONSTRAINT fk_daily_health_horse FOREIGN KEY (horse_id) REFERENCES horses(id),
    CONSTRAINT fk_daily_health_groom FOREIGN KEY (groom_id) REFERENCES users(id),
    CONSTRAINT fk_daily_health_record FOREIGN KEY (record_id) REFERENCES medical_records(id),
    CONSTRAINT fk_daily_health_incident FOREIGN KEY (incident_id) REFERENCES incidents(id)
) CHARACTER SET utf8mb4;

CREATE TABLE IF NOT EXISTS daily_health_check_items (
    check_id BIGINT NOT NULL,
    item_position INT NOT NULL,
    item_label VARCHAR(120) NOT NULL,
    finding VARCHAR(24) NOT NULL,
    item_note VARCHAR(500),
    PRIMARY KEY (check_id, item_position),
    CONSTRAINT fk_daily_health_items FOREIGN KEY (check_id) REFERENCES daily_health_checks(id)
) CHARACTER SET utf8mb4;
