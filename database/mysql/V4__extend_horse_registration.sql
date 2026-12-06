-- RTMS (Racehorse Training & Management System) - MySQL 8.0+
-- V4: extend horse registration and admission fields without modifying applied migrations.

ALTER TABLE `users`
  ADD COLUMN `last_login_at` DATETIME(3) NULL;

ALTER TABLE `stalls`
  ADD COLUMN `is_active` TINYINT(1) NOT NULL DEFAULT 1;

ALTER TABLE `horse_admissions`
  ADD COLUMN `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  ADD COLUMN `updated_at` DATETIME(3) NULL;

ALTER TABLE `horses`
  MODIFY COLUMN `photo_url` VARCHAR(500) NULL,
  ADD COLUMN `photo_public_id` VARCHAR(255) NULL,
  ADD COLUMN `deleted` TINYINT(1) NOT NULL DEFAULT 0,
  ADD COLUMN `registration_status` VARCHAR(20) NULL,
  ADD COLUMN `registration_submitted_at` DATETIME(3) NULL,
  ADD COLUMN `registration_review_reason` VARCHAR(500) NULL,
  ADD COLUMN `registration_reviewed_at` DATETIME(3) NULL,
  ADD COLUMN `registration_reviewed_by` BIGINT NULL,
  ADD CONSTRAINT `ck_horses_registration_status`
    CHECK (registration_status IS NULL OR registration_status IN ('DRAFT','SUBMITTED','APPROVED','REJECTED')),
  ADD CONSTRAINT `fk_horses_registration_reviewed_by`
    FOREIGN KEY (`registration_reviewed_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `admission_documents`
  ADD COLUMN `original_name` VARCHAR(255) NULL,
  ADD COLUMN `content_type` VARCHAR(100) NULL;

ALTER TABLE `medical_records`
  ADD COLUMN `fit_for_training` TINYINT(1) NULL,
  ADD COLUMN `approved_for_admission` TINYINT(1) NULL;

CREATE TABLE `horse_documents` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `horse_id` BIGINT NOT NULL,
  `doc_type` VARCHAR(30) NOT NULL,
  `file_url` VARCHAR(500) NOT NULL,
  `public_id` VARCHAR(255) NOT NULL,
  `resource_type` VARCHAR(255) NOT NULL,
  `file_name` VARCHAR(255) NOT NULL,
  `uploaded_at` DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT `pk_horse_documents` PRIMARY KEY (`id`),
  CONSTRAINT `fk_horse_documents_horse_id`
    FOREIGN KEY (`horse_id`) REFERENCES `horses` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
