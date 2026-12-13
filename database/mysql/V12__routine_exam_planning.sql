CREATE TABLE routine_exam_plans (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    area_id INT NOT NULL,
    start_date DATE NOT NULL,
    updated_on DATE NOT NULL,
    interval_weeks INT NOT NULL,
    CONSTRAINT uq_routine_plan_area UNIQUE (area_id),
    CONSTRAINT fk_routine_plan_area FOREIGN KEY (area_id) REFERENCES stable_areas(id),
    CONSTRAINT ck_routine_plan_period CHECK (interval_weeks > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE routine_exam_plan_days (
    plan_id BIGINT NOT NULL,
    day_of_week VARCHAR(16) NOT NULL,
    shift_type VARCHAR(16) NOT NULL,
    PRIMARY KEY (plan_id, day_of_week),
    CONSTRAINT fk_routine_plan_days_plan FOREIGN KEY (plan_id) REFERENCES routine_exam_plans(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE routine_exam_rounds (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    area_id INT NOT NULL,
    scheduled_for DATE NOT NULL,
    shift_type VARCHAR(16) NOT NULL,
    CONSTRAINT uq_routine_round_date_area UNIQUE (scheduled_for, area_id),
    CONSTRAINT fk_routine_round_area FOREIGN KEY (area_id) REFERENCES stable_areas(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
