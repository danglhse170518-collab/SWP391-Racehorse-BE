-- Vị trí đầu tiên vẫn nằm ở medical_records.injury_location, kể cả các phiếu đã lập trước V13.
CREATE TABLE IF NOT EXISTS medical_record_extra_locations (
    record_id BIGINT NOT NULL,
    position_index INT NOT NULL,
    location_name VARCHAR(50) NOT NULL,
    PRIMARY KEY (record_id, position_index),
    CONSTRAINT fk_extra_location_record FOREIGN KEY (record_id) REFERENCES medical_records(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
