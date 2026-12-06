-- Apply after V4 to support accounts created by the existing staff and owner APIs.
ALTER TABLE users
  MODIFY COLUMN email VARCHAR(255) NOT NULL,
  MODIFY COLUMN phone VARCHAR(20) NULL,
  ADD COLUMN updated_at DATETIME(3) NULL;

ALTER TABLE horses ADD COLUMN updated_at DATETIME(3) NULL;
