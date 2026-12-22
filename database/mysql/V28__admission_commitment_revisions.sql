CREATE TABLE IF NOT EXISTS admission_commitment_revisions (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    version_code VARCHAR(32) NOT NULL UNIQUE,
    content_json MEDIUMTEXT NOT NULL,
    published_by BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6)
) CHARACTER SET utf8mb4;
