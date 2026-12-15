-- RTMS (Racehorse Training & Management System) - MySQL 8.0+
-- V1: create tables, primary keys, unique keys and checks
-- Kind: schema (DDL). Generated from the SRS database design; do not edit after it has been applied anywhere.

SET NAMES utf8mb4;

CREATE TABLE `roles` (
  `id` INT NOT NULL AUTO_INCREMENT,
  `code` VARCHAR(30) NOT NULL,
  `name` VARCHAR(50) NOT NULL,
  CONSTRAINT `pk_roles` PRIMARY KEY (`id`),
  CONSTRAINT `uq_roles_code` UNIQUE (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='The five roles of the system (HEAD_TRAINER, VETERINARIAN, GROOM, HORSE_OWNER, CLUB_MANAGER).';

CREATE TABLE `permissions` (
  `id` INT NOT NULL AUTO_INCREMENT,
  `code` VARCHAR(50) NOT NULL,
  `description` VARCHAR(255) NULL,
  CONSTRAINT `pk_permissions` PRIMARY KEY (`id`),
  CONSTRAINT `uq_permissions_code` UNIQUE (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Named permissions such as HORSE_MANAGE, TRAINING_PLAN_EDIT or TRAINING_LOCK_MANAGE.';

CREATE TABLE `role_permissions` (
  `role_id` INT NOT NULL,
  `permission_id` INT NOT NULL,
  CONSTRAINT `pk_role_permissions` PRIMARY KEY (`role_id`, `permission_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Which permissions each role has (many-to-many between roles and permissions).';

CREATE TABLE `users` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `role_id` INT NOT NULL,
  `full_name` VARCHAR(150) NOT NULL,
  `email` VARCHAR(150) NOT NULL,
  `phone` VARCHAR(10) NOT NULL,
  `password_hash` VARCHAR(100) NOT NULL,
  `avatar_url` VARCHAR(500) NULL,
  `is_active` TINYINT(1) NOT NULL DEFAULT 1,
  `email_verified` TINYINT(1) NOT NULL DEFAULT 0,
  `must_change_password` TINYINT(1) NOT NULL DEFAULT 1,
  `failed_login_count` INT NULL DEFAULT 0,
  `locked_until` DATETIME(3) NULL,
  `tokens_valid_after` DATETIME(3) NULL,
  `created_at` DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT `pk_users` PRIMARY KEY (`id`),
  CONSTRAINT `uq_users_email` UNIQUE (`email`),
  CONSTRAINT `uq_users_phone` UNIQUE (`phone`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Every account: role, name, email, phone, password hash, active flag, first-login flag and failed log-in data.';

CREATE TABLE `staff_profiles` (
  `user_id` BIGINT NOT NULL,
  `license_number` VARCHAR(30) NULL,
  `specialty` VARCHAR(100) NULL,
  `experience_years` INT NULL,
  `hired_date` DATE NULL,
  `deactivated_at` DATETIME(3) NULL,
  CONSTRAINT `pk_staff_profiles` PRIMARY KEY (`user_id`),
  CONSTRAINT `uq_staff_profiles_license_number` UNIQUE (`license_number`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Role profile of a staff account (one-to-one with users): veterinary license number, specialty, years of experience and hire date.';

CREATE TABLE `owner_profiles` (
  `user_id` BIGINT NOT NULL,
  `address` VARCHAR(255) NULL,
  `citizen_id` VARCHAR(12) NULL,
  `tax_code` VARCHAR(14) NULL,
  CONSTRAINT `pk_owner_profiles` PRIMARY KEY (`user_id`),
  CONSTRAINT `uq_owner_profiles_citizen_id` UNIQUE (`citizen_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Profile of a Horse Owner account (one-to-one with users): address, citizen ID or tax code used in cost reports.';

CREATE TABLE `email_verifications` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `code_hash` VARCHAR(100) NOT NULL,
  `expires_at` DATETIME(3) NOT NULL,
  `attempts` INT NULL DEFAULT 0,
  `resend_count` INT NULL DEFAULT 0,
  `sent_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `verified_at` DATETIME(3) NULL,
  CONSTRAINT `pk_email_verifications` PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Email verification codes of a Horse Owner sign-up: hashed code, expiry, wrong tries and resend count.';

CREATE TABLE `password_reset_codes` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `code_hash` VARCHAR(100) NOT NULL,
  `expires_at` DATETIME(3) NOT NULL,
  `attempts` INT NOT NULL DEFAULT 0,
  `sent_at` DATETIME(3) NOT NULL,
  `used_at` DATETIME(3) NULL,
  CONSTRAINT `pk_password_reset_codes` PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Password reset codes sent by email, with expiry time and used flag.';

CREATE TABLE `stable_areas` (
  `id` INT NOT NULL AUTO_INCREMENT,
  `name` VARCHAR(100) NOT NULL,
  `description` VARCHAR(255) NULL,
  `is_medicine_store` TINYINT(1) NOT NULL DEFAULT 0,
  `is_quarantine` TINYINT(1) NOT NULL DEFAULT 0,
  CONSTRAINT `pk_stable_areas` PRIMARY KEY (`id`),
  CONSTRAINT `uq_stable_areas_name` UNIQUE (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Areas (barns) of the stable; special areas are the medicine store and the isolation (quarantine) area.';

CREATE TABLE `stalls` (
  `id` INT NOT NULL AUTO_INCREMENT,
  `area_id` INT NOT NULL,
  `code` VARCHAR(20) NOT NULL,
  `groom_id` BIGINT NULL,
  `status` VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE',
  CONSTRAINT `pk_stalls` PRIMARY KEY (`id`),
  CONSTRAINT `uq_stalls_code` UNIQUE (`code`),
  CONSTRAINT `ck_stalls_1` CHECK (status IN ('AVAILABLE','RESERVED','OCCUPIED','MAINTENANCE','CLOSED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Stalls inside an area, each with one assigned Groom and a status (Available, Reserved, Occupied, Maintenance, Closed). The number of stalls that are not Closed is the capacity of the training center.';

CREATE TABLE `stall_assignments` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `horse_id` BIGINT NOT NULL,
  `stall_id` INT NULL,
  `moved_in_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `moved_out_at` DATETIME(3) NULL,
  `moved_by` BIGINT NULL,
  `reason` VARCHAR(200) NOT NULL,
  CONSTRAINT `pk_stall_assignments` PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='History of which horse was in which stall and when, who moved it and why.';

CREATE TABLE `horse_admissions` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `horse_id` BIGINT NOT NULL,
  `status` VARCHAR(20) NOT NULL,
  `submitted_at` DATETIME(3) NULL,
  `reviewed_by` BIGINT NULL,
  `return_reason` VARCHAR(500) NULL,
  `queued_at` DATETIME(3) NULL,
  `queue_reason` VARCHAR(20) NULL,
  `skip_reason` VARCHAR(500) NULL,
  `reserved_stall_id` INT NULL,
  `arrival_date` DATE NULL,
  `papers_checked` TINYINT(1) NOT NULL DEFAULT 0,
  `exam_record_id` BIGINT NULL,
  `not_fit` TINYINT(1) NOT NULL DEFAULT 0,
  `decided_by` BIGINT NULL,
  `decided_at` DATETIME(3) NULL,
  `decision_reason` VARCHAR(500) NULL,
  `cancelled_at` DATETIME(3) NULL,
  `queue_check_sent_at` DATETIME(3) NULL,
  `queue_confirmed_at` DATETIME(3) NULL,
  CONSTRAINT `pk_horse_admissions` PRIMARY KEY (`id`),
  CONSTRAINT `ck_horse_admissions_1` CHECK (status IN ('DRAFT','SUBMITTED','RETURNED','WAITING_STALL','SCHEDULED','ADMITTED','REJECTED','CANCELLED')),
  CONSTRAINT `ck_horse_admissions_2` CHECK (queue_reason IS NULL OR queue_reason IN ('NO_STALL','NO_STAFF'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Admission dossier of a horse: status (Draft, Submitted, Returned, Waiting for stall, Scheduled, Admitted, Rejected, Cancelled), review, reserved stall, arrival date, paper and microchip check, admission examination with the Not fit flag, decision and cancellation.';

CREATE TABLE `previous_race_records` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `horse_id` BIGINT NOT NULL,
  `race_name` VARCHAR(150) NOT NULL,
  `race_date` DATE NOT NULL,
  `racecourse` VARCHAR(150) NULL,
  `distance_m` INT NULL,
  `finish_position` INT NULL,
  `prize_amount` DECIMAL(14,0) NULL,
  CONSTRAINT `pk_previous_race_records` PRIMARY KEY (`id`),
  CONSTRAINT `ck_previous_race_records_1` CHECK (finish_position IS NULL OR finish_position >= 1),
  CONSTRAINT `ck_previous_race_records_2` CHECK (distance_m IS NULL OR distance_m > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Races a horse ran before coming to the training center, declared by the owner in the dossier: race, date, racecourse, distance, finishing position and prize.';

CREATE TABLE `admission_documents` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `admission_id` BIGINT NOT NULL,
  `doc_type` VARCHAR(30) NOT NULL,
  `file_url` VARCHAR(500) NOT NULL,
  `public_id` VARCHAR(255) NULL,
  `resource_type` VARCHAR(10) NULL,
  `uploaded_at` DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT `pk_admission_documents` PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Photos or scans of the papers uploaded with a dossier (registration papers, ownership proof, vaccination book).';

CREATE TABLE `horses` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `code` VARCHAR(10) NULL,
  `name` VARCHAR(100) NOT NULL,
  `photo_url` VARCHAR(500) NOT NULL,
  `breed` VARCHAR(50) NULL,
  `birth_date` DATE NULL,
  `sex` VARCHAR(10) NOT NULL,
  `color` VARCHAR(50) NULL,
  `microchip_id` VARCHAR(15) NULL,
  `registration_no` VARCHAR(30) NULL,
  `sire_id` BIGINT NULL,
  `dam_id` BIGINT NULL,
  `is_external` TINYINT(1) NOT NULL DEFAULT 0,
  `owner_id` BIGINT NULL,
  `trainer_id` BIGINT NULL,
  `vet_id` BIGINT NULL,
  `stall_id` INT NULL,
  `weight_kg` DECIMAL(5,1) NULL,
  `declared_medical_history` VARCHAR(1000) NULL,
  `health_status` VARCHAR(20) NULL,
  `is_training_locked` TINYINT(1) NOT NULL DEFAULT 0,
  `life_status` VARCHAR(20) NOT NULL,
  `admitted_at` DATE NULL,
  `departed_at` DATE NULL,
  `departure_type` VARCHAR(20) NULL,
  `departure_note` VARCHAR(500) NULL,
  `service_package` VARCHAR(20) NULL,
  `created_at` DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT `pk_horses` PRIMARY KEY (`id`),
  CONSTRAINT `uq_horses_code` UNIQUE (`code`),
  CONSTRAINT `uq_horses_microchip_id` UNIQUE (`microchip_id`),
  CONSTRAINT `uq_horses_stall_id` UNIQUE (`stall_id`),
  CONSTRAINT `ck_horses_1` CHECK (sex IN ('MALE','FEMALE','GELDING')),
  CONSTRAINT `ck_horses_2` CHECK (health_status IS NULL OR health_status IN ('ELIGIBLE','MONITORING','INJURED','QUARANTINE')),
  CONSTRAINT `ck_horses_3` CHECK (life_status IN ('PENDING_ADMISSION','NOT_ADMITTED','ACTIVE','RETIRED','SOLD','WITHDRAWN','DECEASED','EXTERNAL')),
  CONSTRAINT `ck_horses_4` CHECK (departure_type IS NULL OR departure_type IN ('RETIRED','SOLD','WITHDRAWN','DECEASED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Profile of every horse: code, name, birth date, sex, color, microchip, registration number, pedigree (sire and dam), owner, stall, health status, lock flag, admission date and life status (Pending admission, Not admitted, Active, Retired, Sold, Withdrawn, Deceased, External), responsible Head Trainer and Veterinarian and departure date, type and note. Outside sires and dams are stored as External horses.';

CREATE TABLE `training_plan_templates` (
  `id` INT NOT NULL AUTO_INCREMENT,
  `phase` VARCHAR(20) NOT NULL,
  `name` VARCHAR(100) NOT NULL,
  `min_age_years` INT NULL,
  `sessions_per_week` INT NULL,
  `min_distance_m` INT NULL,
  `max_distance_m` INT NULL,
  `light_pct` INT NULL,
  `medium_pct` INT NULL,
  `heavy_pct` INT NULL,
  `is_active` TINYINT(1) NOT NULL DEFAULT 1,
  CONSTRAINT `pk_training_plan_templates` PRIMARY KEY (`id`),
  CONSTRAINT `uq_training_plan_templates_name` UNIQUE (`name`),
  CONSTRAINT `ck_training_plan_templates_1` CHECK (phase IN ('BASE','BUILD','PEAK','TAPER','RECOVERY')),
  CONSTRAINT `ck_training_plan_templates_2` CHECK (max_distance_m >= min_distance_m),
  CONSTRAINT `ck_training_plan_templates_3` CHECK (light_pct + medium_pct + heavy_pct = 100)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Standard plans per phase (Base, Build, Peak, Taper, Recovery): minimum age, sessions per week, distance range and the share of Light, Medium and Heavy sessions. Plans are built from them and sessions outside their ranges raise a warning.';

CREATE TABLE `training_plans` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `horse_id` BIGINT NOT NULL,
  `trainer_id` BIGINT NOT NULL,
  `template_id` INT NULL,
  `phase` VARCHAR(20) NOT NULL,
  `start_date` DATE NOT NULL,
  `end_date` DATE NOT NULL,
  `goal` VARCHAR(500) NULL,
  `status` VARCHAR(20) NOT NULL,
  `closed_at` DATETIME(3) NULL,
  `created_at` DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT `pk_training_plans` PRIMARY KEY (`id`),
  CONSTRAINT `ck_training_plans_1` CHECK (phase IN ('BASE','BUILD','PEAK','TAPER','RECOVERY')),
  CONSTRAINT `ck_training_plans_2` CHECK (end_date >= start_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Training plans of a horse by a Head Trainer: phase, dates, goal and status.';

CREATE TABLE `training_sessions` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `plan_id` BIGINT NOT NULL,
  `session_date` DATE NOT NULL,
  `start_time` TIME NULL,
  `distance_m` INT NOT NULL,
  `volume` VARCHAR(100) NULL,
  `surface` VARCHAR(20) NOT NULL,
  `intensity` VARCHAR(10) NOT NULL,
  `groom_id` BIGINT NULL,
  `status` VARCHAR(20) NOT NULL,
  `rating` TINYINT NULL,
  `trainer_comment` VARCHAR(1000) NULL,
  `evaluated_at` DATETIME(3) NULL,
  `completed_at` DATETIME(3) NULL,
  `cancel_reason` VARCHAR(500) NULL,
  CONSTRAINT `pk_training_sessions` PRIMARY KEY (`id`),
  CONSTRAINT `ck_training_sessions_1` CHECK (distance_m BETWEEN 200 AND 5000),
  CONSTRAINT `ck_training_sessions_2` CHECK (intensity IN ('LIGHT','MEDIUM','HEAVY')),
  CONSTRAINT `ck_training_sessions_3` CHECK (surface IN ('TURF','DIRT','SYNTHETIC','SAND')),
  CONSTRAINT `ck_training_sessions_4` CHECK (status IN ('PLANNED','DONE','CANCELED','MISSED')),
  CONSTRAINT `ck_training_sessions_5` CHECK (rating IS NULL OR rating BETWEEN 1 AND 5)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Sessions of a plan: date, distance, volume, surface, intensity, assigned Groom, status and the evaluation of the Head Trainer.';

CREATE TABLE `session_videos` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `session_id` BIGINT NOT NULL,
  `video_url` VARCHAR(500) NOT NULL,
  `uploaded_at` DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT `pk_session_videos` PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Links to videos of a training session or trial run.';

CREATE TABLE `vital_signs` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `session_id` BIGINT NULL,
  `record_id` BIGINT NULL,
  `recorded_by` BIGINT NOT NULL,
  `heart_rate_bpm` INT NOT NULL,
  `respiratory_rate` INT NULL,
  `temperature_c` DECIMAL(3,1) NOT NULL,
  `speed_kmh` DECIMAL(4,1) NULL,
  `weight_kg` DECIMAL(5,1) NULL,
  `recorded_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT `pk_vital_signs` PRIMARY KEY (`id`),
  CONSTRAINT `ck_vital_signs_1` CHECK ((session_id IS NULL) <> (record_id IS NULL)),
  CONSTRAINT `ck_vital_signs_2` CHECK (heart_rate_bpm BETWEEN 20 AND 250),
  CONSTRAINT `ck_vital_signs_3` CHECK (respiratory_rate IS NULL OR respiratory_rate BETWEEN 4 AND 150),
  CONSTRAINT `ck_vital_signs_4` CHECK (temperature_c BETWEEN 35.0 AND 42.0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Heart rate, respiratory rate, temperature, speed and weight entered by the Veterinarian, either after a training session or during an examination (exactly one of the two is set).';

CREATE TABLE `threshold_alerts` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `vital_sign_id` BIGINT NOT NULL,
  `horse_id` BIGINT NOT NULL,
  `metric` VARCHAR(30) NOT NULL,
  `value` DECIMAL(6,1) NOT NULL,
  `threshold` DECIMAL(6,1) NOT NULL,
  `handled_by` BIGINT NULL,
  `handled_at` DATETIME(3) NULL,
  CONSTRAINT `pk_threshold_alerts` PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Alerts raised when a vital sign is outside the threshold, and who handled them.';

CREATE TABLE `incidents` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `horse_id` BIGINT NOT NULL,
  `reported_by` BIGINT NOT NULL,
  `incident_type` VARCHAR(20) NOT NULL,
  `description` VARCHAR(1000) NULL,
  `is_urgent` TINYINT(1) NOT NULL DEFAULT 0,
  `status` VARCHAR(20) NOT NULL,
  `reported_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `handled_by` BIGINT NULL,
  `handled_at` DATETIME(3) NULL,
  `handling_note` VARCHAR(1000) NULL,
  CONSTRAINT `pk_incidents` PRIMARY KEY (`id`),
  INDEX `ix_incidents_status_reported` (`status`, `reported_at`),
  CONSTRAINT `ck_incidents_1` CHECK (incident_type IN ('OFF_FEED','COLIC_SIGNS','FEVER','HOOF_SCRATCH','LAMENESS','OTHER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Incidents reported by Grooms: horse, type, description, urgency and status.';

CREATE TABLE `incident_photos` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `incident_id` BIGINT NULL,
  `photo_url` VARCHAR(500) NOT NULL,
  `public_id` VARCHAR(255) NULL,
  CONSTRAINT `pk_incident_photos` PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Photos attached to an incident (1-5 per incident).';

CREATE TABLE `medical_records` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `horse_id` BIGINT NOT NULL,
  `vet_id` BIGINT NOT NULL,
  `incident_id` BIGINT NULL,
  `exam_type` VARCHAR(20) NOT NULL,
  `exam_date` DATETIME(3) NOT NULL,
  `symptoms` VARCHAR(1000) NULL,
  `diagnosis` VARCHAR(1000) NULL,
  `injury_location` VARCHAR(50) NULL,
  `severity` VARCHAR(10) NULL,
  `treatment_plan` VARCHAR(1000) NULL,
  `health_status_after` VARCHAR(20) NULL,
  `exam_fee` DECIMAL(12,0) NULL,
  CONSTRAINT `pk_medical_records` PRIMARY KEY (`id`),
  CONSTRAINT `ck_medical_records_1` CHECK (severity IS NULL OR severity IN ('MILD','MODERATE','SEVERE')),
  CONSTRAINT `ck_medical_records_2` CHECK (exam_type IN ('ADMISSION','ROUTINE','INCIDENT','FOLLOW_UP'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Examinations of a horse: symptoms, diagnosis, injury location, severity, treatment, resulting health status and the incident that led to it.';

CREATE TABLE `medical_followups` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `record_id` BIGINT NOT NULL,
  `vet_id` BIGINT NOT NULL,
  `note` VARCHAR(1000) NULL,
  `result` VARCHAR(20) NULL,
  `created_at` DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT `pk_medical_followups` PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Follow-up notes added to a medical record after the 24-hour edit window.';

CREATE TABLE `prescriptions` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `record_id` BIGINT NOT NULL,
  `supply_id` INT NOT NULL,
  `quantity` DECIMAL(10,2) NOT NULL,
  `dosage` VARCHAR(100) NULL,
  `duration_days` INT NULL,
  `instructions` VARCHAR(500) NULL,
  `doses_per_day` INT NULL,
  `dose_quantity` DECIMAL(10,2) NULL,
  `start_date` DATE NULL,
  `end_date` DATE NULL,
  CONSTRAINT `pk_prescriptions` PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Medicines prescribed in an examination: medicine, dosage, duration and instructions.';

CREATE TABLE `training_locks` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `horse_id` BIGINT NOT NULL,
  `record_id` BIGINT NOT NULL,
  `placed_by` BIGINT NOT NULL,
  `placed_at` DATETIME(3) NOT NULL,
  `reason` VARCHAR(500) NOT NULL,
  `lifted_by` BIGINT NULL,
  `lifted_at` DATETIME(3) NULL,
  CONSTRAINT `pk_training_locks` PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Training locks placed and lifted by the Veterinarian, with reason and dates.';

CREATE TABLE `preventive_care` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `horse_id` BIGINT NOT NULL,
  `care_type` VARCHAR(20) NOT NULL,
  `due_date` DATE NOT NULL,
  `done_date` DATE NULL,
  `done_by` BIGINT NULL,
  `result_note` VARCHAR(500) NULL,
  CONSTRAINT `pk_preventive_care` PRIMARY KEY (`id`),
  CONSTRAINT `ck_preventive_care_1` CHECK (care_type IN ('VACCINATION','DEWORMING','FARRIER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Vaccination, deworming and farrier items of a horse: type, due date, done date and result.';

CREATE TABLE `diet_plans` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `horse_id` BIGINT NOT NULL,
  `proposed_by` BIGINT NOT NULL,
  `approved_by` BIGINT NULL,
  `status` VARCHAR(20) NOT NULL,
  `vet_note` VARCHAR(500) NULL,
  `valid_from` DATE NULL,
  `created_at` DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT `pk_diet_plans` PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Diet plans of a horse: who proposed and approved them, status, vet note and valid-from date.';

CREATE TABLE `diet_items` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `diet_plan_id` BIGINT NOT NULL,
  `meal` VARCHAR(10) NOT NULL,
  `supply_id` INT NOT NULL,
  `quantity` DECIMAL(10,2) NOT NULL,
  CONSTRAINT `pk_diet_items` PRIMARY KEY (`id`),
  CONSTRAINT `ck_diet_items_1` CHECK (meal IN ('MORNING','NOON','EVENING')),
  CONSTRAINT `ck_diet_items_2` CHECK (quantity > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Items of each meal of a diet plan: meal, feed and quantity.';

CREATE TABLE `care_tasks` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `horse_id` BIGINT NOT NULL,
  `groom_id` BIGINT NULL,
  `task_type` VARCHAR(20) NOT NULL,
  `meal` VARCHAR(10) NULL,
  `task_date` DATE NOT NULL,
  `due_time` TIME NULL,
  `status` VARCHAR(20) NOT NULL,
  `done_at` DATETIME(3) NULL,
  `variance_reason` VARCHAR(200) NULL,
  `groom_note` VARCHAR(500) NULL,
  `prescription_id` BIGINT NULL,
  `created_by` BIGINT NULL,
  `reminded_at` DATETIME(3) NULL,
  CONSTRAINT `pk_care_tasks` PRIMARY KEY (`id`),
  INDEX `ix_care_tasks_date_status` (`task_date`, `status`),
  INDEX `ix_care_tasks_groom_date` (`groom_id`, `task_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Daily care tasks of a horse: type, meal, date, assigned Groom, status, confirmation time, the reason when the quantity given differs, the note of the Groom, the prescription of a medication task, due time and when the overdue reminder was sent.';

CREATE TABLE `care_task_items` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `care_task_id` BIGINT NOT NULL,
  `supply_id` INT NOT NULL,
  `planned_quantity` DECIMAL(10,2) NOT NULL,
  `actual_quantity` DECIMAL(10,2) NULL,
  CONSTRAINT `pk_care_task_items` PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Items of a feeding task: the approved quantity and the quantity actually given.';

CREATE TABLE `supplies` (
  `id` INT NOT NULL AUTO_INCREMENT,
  `code` VARCHAR(20) NOT NULL,
  `name` VARCHAR(150) NOT NULL,
  `category` VARCHAR(20) NOT NULL,
  `unit` VARCHAR(20) NOT NULL,
  `unit_price` DECIMAL(12,0) NOT NULL,
  `min_level` DECIMAL(10,2) NULL,
  `is_active` TINYINT(1) NOT NULL DEFAULT 1,
  CONSTRAINT `pk_supplies` PRIMARY KEY (`id`),
  CONSTRAINT `uq_supplies_code` UNIQUE (`code`),
  CONSTRAINT `ck_supplies_1` CHECK (category IN ('FEED','MEDICINE','TOOL')),
  CONSTRAINT `ck_supplies_2` CHECK (unit_price >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Catalog of feed, medicine and tools: code, name, category, unit, unit price and minimum stock level.';

CREATE TABLE `supply_stocks` (
  `supply_id` INT NOT NULL,
  `area_id` INT NOT NULL,
  `quantity` DECIMAL(10,2) NOT NULL,
  CONSTRAINT `pk_supply_stocks` PRIMARY KEY (`supply_id`, `area_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Current quantity of each supply in each stable area.';

CREATE TABLE `supply_transactions` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `supply_id` INT NOT NULL,
  `area_id` INT NOT NULL,
  `horse_id` BIGINT NULL,
  `tx_type` VARCHAR(20) NOT NULL,
  `quantity` DECIMAL(10,2) NOT NULL,
  `unit_price` DECIMAL(12,0) NOT NULL,
  `created_by` BIGINT NULL,
  `created_at` DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3),
  `source_type` VARCHAR(30) NULL,
  `source_id` BIGINT NULL,
  `note` VARCHAR(200) NULL,
  CONSTRAINT `pk_supply_transactions` PRIMARY KEY (`id`),
  INDEX `ix_supply_tx_supply_area_time` (`supply_id`, `area_id`, `created_at`),
  CONSTRAINT `ck_supply_transactions_1` CHECK (tx_type IN ('STOCK_IN','FEEDING','PRESCRIPTION','ADJUSTMENT','LOSS','SHARED_USE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Every stock movement: stock in, feeding, prescription, stocktake adjustment or loss, with the horse it was used for.';

CREATE TABLE `stock_counts` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `area_id` INT NOT NULL,
  `counted_by` BIGINT NOT NULL,
  `counted_at` DATETIME(3) NOT NULL,
  `note` VARCHAR(500) NULL,
  CONSTRAINT `pk_stock_counts` PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Stocktakes of an area by the Club Manager.';

CREATE TABLE `stock_count_items` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `stock_count_id` BIGINT NOT NULL,
  `supply_id` INT NOT NULL,
  `book_quantity` DECIMAL(10,2) NOT NULL,
  `counted_quantity` DECIMAL(10,2) NOT NULL,
  `difference` DECIMAL(10,2) NOT NULL,
  `reason` VARCHAR(200) NULL,
  CONSTRAINT `pk_stock_count_items` PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Lines of a stocktake: book quantity, counted quantity, difference and the reason.';

CREATE TABLE `supply_requests` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `supply_id` INT NOT NULL,
  `area_id` INT NOT NULL,
  `requested_by` BIGINT NOT NULL,
  `requested_at` DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3),
  `quantity` DECIMAL(10,2) NOT NULL,
  `status` VARCHAR(20) NOT NULL,
  `decided_by` BIGINT NULL,
  `decided_at` DATETIME(3) NULL,
  `decision_note` VARCHAR(500) NULL,
  `received_by` BIGINT NULL,
  `received_at` DATETIME(3) NULL,
  CONSTRAINT `pk_supply_requests` PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Replenishment requests from Grooms and the Veterinarian and the decision of the Club Manager.';

CREATE TABLE `races` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `name` VARCHAR(150) NOT NULL,
  `organizer` VARCHAR(150) NULL,
  `race_date` DATETIME(3) NOT NULL,
  `location` VARCHAR(200) NOT NULL,
  `distance_m` INT NOT NULL,
  `surface` VARCHAR(20) NOT NULL,
  `race_class` VARCHAR(20) NULL,
  `min_age` INT NULL,
  `max_age` INT NULL,
  `entry_fee` DECIMAL(12,0) NOT NULL,
  `registration_deadline` DATETIME(3) NOT NULL,
  CONSTRAINT `pk_races` PRIMARY KEY (`id`),
  CONSTRAINT `ck_races_1` CHECK (max_age IS NULL OR min_age IS NULL OR max_age >= min_age)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Race events: name, organizer, date, location, distance, surface, class, age limits, entry fee and registration deadline.';

CREATE TABLE `race_entries` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `race_id` BIGINT NOT NULL,
  `horse_id` BIGINT NOT NULL,
  `registered_by` BIGINT NOT NULL,
  `registered_at` DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3),
  `status` VARCHAR(20) NOT NULL,
  `owner_decided_at` DATETIME(3) NULL,
  `owner_note` VARCHAR(500) NULL,
  `cancel_reason` VARCHAR(500) NULL,
  `canceled_at` DATETIME(3) NULL,
  `finish_position` INT NULL,
  `finish_time` VARCHAR(12) NULL,
  `prize_amount` DECIMAL(14,0) NULL,
  `not_finished` TINYINT(1) NOT NULL DEFAULT 0,
  `result_entered_by` BIGINT NULL,
  `result_entered_at` DATETIME(3) NULL,
  CONSTRAINT `pk_race_entries` PRIMARY KEY (`id`),
  INDEX `ix_race_entries_race_status` (`race_id`, `status`),
  INDEX `ix_race_entries_status_registered` (`status`, `registered_at`),
  CONSTRAINT `ck_race_entries_1` CHECK (status IN ('WAITING_OWNER','CONFIRMED','DECLINED','CANCELED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Entries of horses in races: who registered, owner approval with a note, cancellation with its reason, status and the official result (position, time, not finished) and prize money with who entered it.';

CREATE TABLE `cost_entries` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `horse_id` BIGINT NOT NULL,
  `category` VARCHAR(20) NOT NULL,
  `amount` DECIMAL(14,0) NOT NULL,
  `source_type` VARCHAR(30) NULL,
  `source_id` BIGINT NULL,
  `description` VARCHAR(200) NULL,
  `cost_date` DATE NOT NULL,
  `invoice_line_id` BIGINT NULL,
  CONSTRAINT `pk_cost_entries` PRIMARY KEY (`id`),
  CONSTRAINT `ck_cost_entries_1` CHECK (category IN ('BOARDING','TRAINING','FEED','MEDICAL','ENTRY','SHARED')),
  CONSTRAINT `ck_cost_entries_2` CHECK (amount >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Costs of a horse by category (BOARDING, TRAINING, FEED, MEDICAL, ENTRY, SHARED) with the record that caused them and the invoice line that billed them.';

CREATE TABLE `invoices` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `invoice_no` VARCHAR(20) NOT NULL,
  `owner_id` BIGINT NOT NULL,
  `period_month` CHAR(7) NOT NULL,
  `total_amount` DECIMAL(14,0) NOT NULL,
  `paid_amount` DECIMAL(14,0) NOT NULL DEFAULT 0,
  `status` VARCHAR(20) NOT NULL,
  `issued_by` BIGINT NULL,
  `issued_at` DATETIME(3) NULL,
  `due_date` DATE NOT NULL,
  `last_reminder_day` INT NULL,
  CONSTRAINT `pk_invoices` PRIMARY KEY (`id`),
  CONSTRAINT `uq_invoices_invoice_no` UNIQUE (`invoice_no`),
  CONSTRAINT `ck_invoices_1` CHECK (status IN ('DRAFT','ISSUED','PARTLY_PAID','PAID','OVERDUE')),
  CONSTRAINT `ck_invoices_2` CHECK (paid_amount >= 0),
  CONSTRAINT `ck_invoices_3` CHECK (paid_amount <= total_amount)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Monthly invoices of an owner: period, totals, status (Draft, Issued, Partly paid, Paid, Overdue), who issued it and the due date.';

CREATE TABLE `invoice_lines` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `invoice_id` BIGINT NOT NULL,
  `horse_id` BIGINT NULL,
  `line_type` VARCHAR(20) NOT NULL,
  `description` VARCHAR(255) NULL,
  `amount` DECIMAL(14,0) NOT NULL,
  `adjustment_reason` VARCHAR(500) NULL,
  CONSTRAINT `pk_invoice_lines` PRIMARY KEY (`id`),
  CONSTRAINT `ck_invoice_lines_1` CHECK (line_type IN ('BOARDING','TRAINING','FEED','MEDICAL','ENTRY','SHARED','ADJUSTMENT')),
  CONSTRAINT `ck_invoice_lines_2` CHECK (line_type <> 'ADJUSTMENT' OR adjustment_reason IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Lines of an invoice per horse and type, including adjustment lines with their reason.';

CREATE TABLE `payments` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `invoice_id` BIGINT NOT NULL,
  `amount` DECIMAL(14,0) NOT NULL,
  `method` VARCHAR(10) NOT NULL,
  `reference` VARCHAR(100) NULL,
  `recorded_by` BIGINT NULL,
  `paid_at` DATETIME(3) NOT NULL,
  CONSTRAINT `pk_payments` PRIMARY KEY (`id`),
  CONSTRAINT `ck_payments_1` CHECK (method IN ('PAYOS','TRANSFER','CASH')),
  CONSTRAINT `ck_payments_2` CHECK (amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Money received for an invoice: amount, method (PAYOS, TRANSFER, CASH), reference and who recorded it.';

CREATE TABLE `payment_orders` (
  `order_code` BIGINT NOT NULL,
  `invoice_id` BIGINT NOT NULL,
  `amount` DECIMAL(14,0) NOT NULL,
  `checkout_url` VARCHAR(500) NULL,
  `status` VARCHAR(20) NOT NULL,
  `expires_at` DATETIME(3) NOT NULL,
  `payment_id` BIGINT NULL,
  CONSTRAINT `pk_payment_orders` PRIMARY KEY (`order_code`),
  CONSTRAINT `ck_payment_orders_1` CHECK (amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='PayOS QR payment requests of an invoice: order code, amount, link, status, expiry and the payment it produced.';

CREATE TABLE `notifications` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `title` VARCHAR(200) NOT NULL,
  `content` VARCHAR(1000) NOT NULL,
  `link` VARCHAR(300) NULL,
  `is_read` TINYINT(1) NOT NULL DEFAULT 0,
  `created_at` DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT `pk_notifications` PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='In-app notifications of a user with title, content, link and read flag.';

CREATE TABLE `audit_logs` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `action` VARCHAR(50) NOT NULL,
  `entity` VARCHAR(50) NULL,
  `entity_id` BIGINT NULL,
  `details` TEXT NULL,
  `created_at` DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT `pk_audit_logs` PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Append-only log of important actions: who, what, which record and the details.';

CREATE TABLE `system_settings` (
  `setting_key` VARCHAR(100) NOT NULL,
  `setting_value` VARCHAR(255) NOT NULL,
  `description` VARCHAR(255) NULL,
  CONSTRAINT `pk_system_settings` PRIMARY KEY (`setting_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Configurable numbers such as thresholds, care intervals and deadlines.';
