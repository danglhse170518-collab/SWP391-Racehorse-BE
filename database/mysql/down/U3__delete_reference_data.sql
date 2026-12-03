-- RTMS (Racehorse Training & Management System) - MySQL 8.0+
-- U3: undo V3 (remove reference data)
-- Kind: data (DML). Generated from the SRS database design; do not edit after it has been applied anywhere.

DELETE FROM `stable_areas` WHERE `name` = 'Medicine store' AND `is_medicine_store` = 1;
DELETE FROM `stable_areas` WHERE `name` = 'Isolation area' AND `is_quarantine` = 1;
DELETE FROM `system_settings` WHERE `setting_key` IN ('alert.max_heart_rate_bpm', 'alert.max_temperature_c', 'fee.boarding_monthly_vnd', 'fee.training_monthly_vnd', 'care.vaccination_months', 'care.deworming_months', 'care.farrier_weeks', 'care.overdue_minutes', 'care.low_intake_pct', 'care.low_intake_meals', 'care.time.morning', 'care.time.noon', 'care.time.evening', 'care.time.cleaning', 'race.owner_approval_hours', 'invoice.due_days', 'invoice.block_after_overdue_days', 'payos.qr_valid_minutes', 'login.max_failed', 'login.lock_minutes', 'signup.code_valid_hours', 'feeding.variance_reason_pct', 'stock.loss_alert_pct', 'groom.max_horses', 'trainer.max_horses', 'vet.max_horses', 'queue.confirm_after_days', 'queue.auto_cancel_days', 'plan.missing_alert_days', 'plan.renew_reminder_days', 'session.missed_alert_count', 'load.max_weekly_increase_pct', 'training.min_age_heavy_years');
DELETE FROM `roles` WHERE `id` IN (1, 2, 3, 4, 5);
