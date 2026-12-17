CREATE TABLE IF NOT EXISTS injury_check_items (
    check_id BIGINT NOT NULL,
    item_position INT NOT NULL,
    item_label VARCHAR(120) NOT NULL,
    finding VARCHAR(24) NOT NULL,
    item_note VARCHAR(500),
    PRIMARY KEY (check_id, item_position),
    CONSTRAINT fk_injury_check_item_parent FOREIGN KEY (check_id) REFERENCES injury_checks(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
