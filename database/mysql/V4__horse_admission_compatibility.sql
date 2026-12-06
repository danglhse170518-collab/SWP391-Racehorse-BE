-- Apply to databases created from the original V1 before deploying horse admission.
-- Drafts can exist before an image is uploaded; the older staff UI allows an optional phone.
ALTER TABLE horses MODIFY COLUMN photo_url VARCHAR(500) NULL;
ALTER TABLE users MODIFY COLUMN email VARCHAR(255) NOT NULL, MODIFY COLUMN phone VARCHAR(20) NULL;
