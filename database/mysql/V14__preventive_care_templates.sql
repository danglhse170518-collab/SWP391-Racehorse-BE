-- Chạy một lần sau V13, trước khi khởi động backend mới trên schema chưa được Hibernate cập nhật.
-- Mỗi lần bác sĩ lưu sẽ thêm một phiên bản. Giữ nguyên tất cả lịch trước khi nâng cấp.
CREATE TABLE preventive_care_templates (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    created_at DATETIME(6) NOT NULL,
    created_by BIGINT NOT NULL,
    deworming_every_days INT NOT NULL,
    CONSTRAINT fk_care_template_vet FOREIGN KEY (created_by) REFERENCES users(id),
    CONSTRAINT ck_deworming_days CHECK (deworming_every_days BETWEEN 1 AND 3650)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE preventive_vaccine_rules (
    template_id BIGINT NOT NULL,
    vaccine VARCHAR(40) NOT NULL,
    first_after_days INT NOT NULL,
    primary_doses INT NOT NULL,
    dose_interval_days INT NULL,
    booster_every_days INT NOT NULL,
    PRIMARY KEY (template_id, vaccine),
    CONSTRAINT fk_vaccine_rule_template FOREIGN KEY (template_id) REFERENCES preventive_care_templates(id),
    CONSTRAINT ck_first_after_days CHECK (first_after_days BETWEEN 1 AND 3650),
    CONSTRAINT ck_primary_doses CHECK (primary_doses >= 1),
    CONSTRAINT ck_dose_interval CHECK ((primary_doses = 1 AND dose_interval_days IS NULL)
        OR (primary_doses > 1 AND dose_interval_days IS NOT NULL AND dose_interval_days BETWEEN 1 AND 3650)),
    CONSTRAINT ck_booster_days CHECK (booster_every_days BETWEEN 1 AND 3650)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

ALTER TABLE preventive_care ADD COLUMN template_id BIGINT NULL;
ALTER TABLE preventive_care ADD COLUMN vaccine VARCHAR(40) NULL;
ALTER TABLE preventive_care ADD COLUMN dose_number INT NULL;
ALTER TABLE preventive_care ADD COLUMN nominal_due_date DATE NULL;
ALTER TABLE preventive_care ADD COLUMN hoof_check_day DATE NULL;
ALTER TABLE preventive_care ADD CONSTRAINT fk_care_template FOREIGN KEY (template_id) REFERENCES preventive_care_templates(id);
ALTER TABLE preventive_care ADD CONSTRAINT uq_care_hoof_day UNIQUE (horse_id, hoof_check_day);
