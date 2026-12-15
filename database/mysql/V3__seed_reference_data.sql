-- RTMS (Racehorse Training & Management System) - MySQL 8.0+
-- V3: reference data needed before first use (roles, settings, medicine store)
-- Kind: data (DML). Generated from the SRS database design; do not edit after it has been applied anywhere.

INSERT INTO `roles` (`id`, `code`, `name`) VALUES
  (1, 'CLUB_MANAGER', 'Club Manager'),
  (2, 'HEAD_TRAINER', 'Head Trainer'),
  (3, 'VETERINARIAN', 'Veterinarian'),
  (4, 'GROOM', 'Groom / Stable Hand'),
  (5, 'HORSE_OWNER', 'Horse Owner');

INSERT INTO `system_settings` (`setting_key`, `setting_value`, `description`) VALUES
  ('alert.max_heart_rate_bpm', '220', 'BR-17 center-wide heart rate threshold'),
  ('alert.max_temperature_c', '38.5', 'BR-17 center-wide temperature threshold'),
  ('fee.boarding_monthly_vnd', '6000000', 'BR-41 monthly boarding fee per horse'),
  ('fee.training_monthly_vnd', '4000000', 'BR-41 monthly training fee per horse with an active plan'),
  ('fee.package.basic_monthly_vnd', '6000000', 'Basic package: board, care and up to N sessions a week, no races'),
  ('fee.package.advanced_monthly_vnd', '10000000', 'Advanced package: board, care, full training and race entries'),
  ('package.basic.max_sessions_per_week', '3', 'Most training sessions a week for a Basic package horse'),
  ('care.vaccination_months', '6', 'BR-23 vaccination interval'),
  ('care.deworming_months', '3', 'BR-23 deworming interval'),
  ('care.farrier_weeks', '6', 'BR-23 farrier interval'),
  ('care.overdue_minutes', '60', 'BR-26 minutes after the due time before the Groom is reminded and the Club Manager alerted'),
  ('care.low_intake_pct', '70', 'Share of the planned meal below which intake is low'),
  ('care.low_intake_meals', '2', 'Low-intake meals in a row before the Veterinarian is alerted'),
  ('care.time.morning', '06:00', 'Due time of the morning feeding task'),
  ('care.time.noon', '11:30', 'Due time of the noon feeding task'),
  ('care.time.evening', '17:30', 'Due time of the evening feeding task'),
  ('care.time.cleaning', '08:00', 'Due time of the daily stall cleaning task'),
  ('race.owner_approval_hours', '48', 'BR-29 owner approval deadline'),
  ('invoice.due_days', '15', 'BR-48 days to pay after issue'),
  ('invoice.block_after_overdue_days', '30', 'BR-50 overdue days before race entries are blocked'),
  ('payos.qr_valid_minutes', '15', 'BR-49 PayOS QR validity'),
  ('login.max_failed', '5', 'BR-03 failed log-ins before lock'),
  ('login.lock_minutes', '5', 'BR-03 lock time'),
  ('signup.code_valid_hours', '24', 'BR-52 email code validity'),
  ('feeding.variance_reason_pct', '10', 'BR-45 difference that needs a reason'),
  ('stock.loss_alert_pct', '3', 'BR-46 loss that is reported'),
  ('groom.max_horses', '8', 'Most horses one Groom cares for'),
  ('trainer.max_horses', '20', 'Most horses with an active plan per Head Trainer'),
  ('vet.max_horses', '40', 'Most horses per responsible Veterinarian'),
  ('queue.confirm_after_days', '60', 'Days in the stall queue before the owner is asked to confirm'),
  ('queue.auto_cancel_days', '7', 'Days to answer before a waiting dossier is cancelled'),
  ('plan.missing_alert_days', '3', 'Days an eligible horse may stay without an active plan'),
  ('plan.renew_reminder_days', '3', 'Days before a plan ends to remind the trainer'),
  ('session.missed_alert_count', '2', 'Missed sessions in a row before the trainer is alerted'),
  ('load.max_weekly_increase_pct', '20', 'Largest allowed increase of weekly distance'),
  ('training.min_age_heavy_years', '2', 'Minimum age for Heavy sessions');

INSERT INTO `stable_areas` (`name`, `description`, `is_medicine_store`) VALUES
  ('Medicine store', 'Medicines used by prescriptions (BR-44)', 1);

INSERT INTO `stable_areas` (`name`, `description`, `is_quarantine`) VALUES
  ('Isolation area', 'Stalls for horses in quarantine', 1);

-- The first Club Manager account is created by the application bootstrap (BR-37) so that its password
-- is hashed with BCrypt by the application; it is intentionally not inserted here.
