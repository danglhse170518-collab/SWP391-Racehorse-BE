-- RTMS (Racehorse Training & Management System) - MySQL 8.0+
-- U4: undo V4. Run before U3, U2 and U1.

ALTER TABLE `horses`
  DROP FOREIGN KEY `fk_horses_registration_reviewed_by`,
  DROP CHECK `ck_horses_registration_status`;

DROP TABLE IF EXISTS `horse_documents`;

UPDATE `horses` SET `photo_url` = '' WHERE `photo_url` IS NULL;

ALTER TABLE `horses`
  MODIFY COLUMN `photo_url` VARCHAR(500) NOT NULL,
  DROP COLUMN `registration_reviewed_by`,
  DROP COLUMN `registration_reviewed_at`,
  DROP COLUMN `registration_review_reason`,
  DROP COLUMN `registration_submitted_at`,
  DROP COLUMN `registration_status`,
  DROP COLUMN `deleted`,
  DROP COLUMN `photo_public_id`;

ALTER TABLE `admission_documents`
  DROP COLUMN `content_type`,
  DROP COLUMN `original_name`;

ALTER TABLE `medical_records`
  DROP COLUMN `approved_for_admission`,
  DROP COLUMN `fit_for_training`;

ALTER TABLE `horse_admissions`
  DROP COLUMN `updated_at`,
  DROP COLUMN `created_at`;

ALTER TABLE `stalls`
  DROP COLUMN `is_active`;

ALTER TABLE `users`
  DROP COLUMN `last_login_at`;
