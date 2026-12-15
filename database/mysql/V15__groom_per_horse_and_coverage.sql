-- Flow 04: Groom gắn theo từng ngựa (tối đa 2 ngựa mỗi Groom), Groom báo nghỉ và trực thay.
-- Database tạo trước đó nhận cột và bảng này từ Hibernate ddl-auto=update (xem CONTRIBUTING 6a);
-- khi khởi động, ngựa chưa có Groom lấy Groom của ô chuồng đang ở.
ALTER TABLE horses ADD COLUMN groom_id BIGINT NULL AFTER vet_id;
ALTER TABLE horses ADD CONSTRAINT fk_horses_groom FOREIGN KEY (groom_id) REFERENCES users (id);
UPDATE horses h JOIN stalls s ON s.id = h.stall_id SET h.groom_id = s.groom_id
 WHERE h.groom_id IS NULL AND h.life_status = 'ACTIVE' AND h.deleted = 0;

CREATE TABLE groom_leave_requests (
    id BIGINT NOT NULL AUTO_INCREMENT,
    groom_id BIGINT NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NULL COMMENT 'Trống: chưa biết ngày quay lại; khi đã quay lại là ngày nghỉ cuối cùng',
    reason VARCHAR(500) NOT NULL,
    status VARCHAR(20) NOT NULL,
    mode VARCHAR(20) NULL,
    reviewed_by BIGINT NULL,
    reviewed_at DATETIME NULL,
    review_note VARCHAR(500) NULL,
    created_at DATETIME NOT NULL,
    returned_at DATETIME NULL,
    PRIMARY KEY (id),
    KEY ix_groom_leave_groom (groom_id, status),
    CONSTRAINT ck_groom_leave_status CHECK (status IN ('PENDING','APPROVED','REJECTED','CANCELLED','ENDED')),
    CONSTRAINT ck_groom_leave_mode CHECK (mode IS NULL OR mode IN ('DAY','UNTIL_DATE','UNTIL_RETURN')),
    CONSTRAINT fk_groom_leave_groom FOREIGN KEY (groom_id) REFERENCES users (id),
    CONSTRAINT fk_groom_leave_reviewer FOREIGN KEY (reviewed_by) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE groom_coverages (
    id BIGINT NOT NULL AUTO_INCREMENT,
    horse_id BIGINT NOT NULL,
    primary_groom_id BIGINT NULL,
    substitute_id BIGINT NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NULL COMMENT 'Trống: đến khi Groom chính quay lại; trước start_date nghĩa là đã hủy',
    mode VARCHAR(20) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    approved_by BIGINT NOT NULL,
    leave_id BIGINT NULL,
    created_at DATETIME NOT NULL,
    ended_at DATETIME NULL,
    ended_by BIGINT NULL,
    PRIMARY KEY (id),
    KEY ix_groom_coverage_horse (horse_id, start_date),
    KEY ix_groom_coverage_substitute (substitute_id, start_date),
    CONSTRAINT ck_groom_coverage_mode CHECK (mode IN ('DAY','UNTIL_DATE','UNTIL_RETURN')),
    CONSTRAINT fk_groom_coverage_horse FOREIGN KEY (horse_id) REFERENCES horses (id),
    CONSTRAINT fk_groom_coverage_primary FOREIGN KEY (primary_groom_id) REFERENCES users (id),
    CONSTRAINT fk_groom_coverage_substitute FOREIGN KEY (substitute_id) REFERENCES users (id),
    CONSTRAINT fk_groom_coverage_approver FOREIGN KEY (approved_by) REFERENCES users (id),
    CONSTRAINT fk_groom_coverage_leave FOREIGN KEY (leave_id) REFERENCES groom_leave_requests (id),
    CONSTRAINT fk_groom_coverage_ended_by FOREIGN KEY (ended_by) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
-- Trùng thời gian trên cùng một ngựa và giới hạn 2 ngựa mỗi Groom được kiểm tra ở backend (GroomAssignmentService).

-- Một giới hạn cho tiếp nhận và trực thay: mỗi Groom tối đa 2 ngựa (ngựa chính và ngựa trực thay).
UPDATE system_settings SET setting_value = '2', description = 'Most horses one Groom cares for, primary and covering'
 WHERE setting_key = 'groom.max_horses' AND setting_value = '8';
