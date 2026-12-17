CREATE TABLE injury_check_plans (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    record_id BIGINT NOT NULL,
    author_id BIGINT NOT NULL,
    stage VARCHAR(100) NOT NULL,
    shift_type VARCHAR(16) NOT NULL,
    effective_from DATE NOT NULL,
    created_at DATETIME(6) NOT NULL,
    INDEX ix_check_plan_case (record_id, effective_from),
    FOREIGN KEY (record_id) REFERENCES medical_records(id),
    FOREIGN KEY (author_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE injury_check_plan_labels (
    plan_id BIGINT NOT NULL,
    item_position INT NOT NULL,
    item_label VARCHAR(120) NOT NULL,
    PRIMARY KEY (plan_id, item_position),
    FOREIGN KEY (plan_id) REFERENCES injury_check_plans(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

ALTER TABLE injury_checks ADD COLUMN plan_id BIGINT NULL,
    ADD CONSTRAINT fk_injury_checks_plan FOREIGN KEY (plan_id) REFERENCES injury_check_plans(id);
