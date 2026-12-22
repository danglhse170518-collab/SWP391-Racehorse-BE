CREATE TABLE IF NOT EXISTS horse_withdrawal_requests (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    horse_id BIGINT NOT NULL,
    owner_id BIGINT NOT NULL,
    requested_at DATETIME(6) NOT NULL,
    withdrawal_date DATE NOT NULL,
    reason VARCHAR(500),
    status VARCHAR(20) NOT NULL,
    closed_at DATETIME(6),
    CONSTRAINT fk_withdrawal_horse FOREIGN KEY (horse_id) REFERENCES horses(id),
    CONSTRAINT fk_withdrawal_owner FOREIGN KEY (owner_id) REFERENCES users(id),
    INDEX ix_withdrawal_horse (horse_id, status),
    INDEX ix_withdrawal_owner (owner_id, status),
    INDEX ix_withdrawal_due (status, withdrawal_date)
) CHARACTER SET utf8mb4;
