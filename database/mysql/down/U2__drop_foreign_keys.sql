-- RTMS (Racehorse Training & Management System) - MySQL 8.0+
-- U2: undo V2 (drop foreign keys)
-- Kind: schema (DDL). Generated from the SRS database design; do not edit after it has been applied anywhere.

ALTER TABLE `role_permissions`
  DROP FOREIGN KEY `fk_role_permissions_role_id`,
  DROP FOREIGN KEY `fk_role_permissions_permission_id`;

ALTER TABLE `users`
  DROP FOREIGN KEY `fk_users_role_id`;

ALTER TABLE `staff_profiles`
  DROP FOREIGN KEY `fk_staff_profiles_user_id`;

ALTER TABLE `owner_profiles`
  DROP FOREIGN KEY `fk_owner_profiles_user_id`;

ALTER TABLE `email_verifications`
  DROP FOREIGN KEY `fk_email_verifications_user_id`;

ALTER TABLE `password_reset_codes`
  DROP FOREIGN KEY `fk_password_reset_codes_user_id`;

ALTER TABLE `stalls`
  DROP FOREIGN KEY `fk_stalls_area_id`,
  DROP FOREIGN KEY `fk_stalls_groom_id`;

ALTER TABLE `stall_assignments`
  DROP FOREIGN KEY `fk_stall_assignments_horse_id`,
  DROP FOREIGN KEY `fk_stall_assignments_stall_id`,
  DROP FOREIGN KEY `fk_stall_assignments_moved_by`;

ALTER TABLE `horse_admissions`
  DROP FOREIGN KEY `fk_horse_admissions_horse_id`,
  DROP FOREIGN KEY `fk_horse_admissions_reviewed_by`,
  DROP FOREIGN KEY `fk_horse_admissions_reserved_stall_id`,
  DROP FOREIGN KEY `fk_horse_admissions_exam_record_id`,
  DROP FOREIGN KEY `fk_horse_admissions_decided_by`;

ALTER TABLE `previous_race_records`
  DROP FOREIGN KEY `fk_previous_race_records_horse_id`;

ALTER TABLE `admission_documents`
  DROP FOREIGN KEY `fk_admission_documents_admission_id`;

ALTER TABLE `horses`
  DROP FOREIGN KEY `fk_horses_sire_id`,
  DROP FOREIGN KEY `fk_horses_dam_id`,
  DROP FOREIGN KEY `fk_horses_owner_id`,
  DROP FOREIGN KEY `fk_horses_trainer_id`,
  DROP FOREIGN KEY `fk_horses_vet_id`,
  DROP FOREIGN KEY `fk_horses_stall_id`;

ALTER TABLE `training_plans`
  DROP FOREIGN KEY `fk_training_plans_horse_id`,
  DROP FOREIGN KEY `fk_training_plans_trainer_id`,
  DROP FOREIGN KEY `fk_training_plans_template_id`;

ALTER TABLE `training_sessions`
  DROP FOREIGN KEY `fk_training_sessions_plan_id`,
  DROP FOREIGN KEY `fk_training_sessions_groom_id`;

ALTER TABLE `session_videos`
  DROP FOREIGN KEY `fk_session_videos_session_id`;

ALTER TABLE `vital_signs`
  DROP FOREIGN KEY `fk_vital_signs_session_id`,
  DROP FOREIGN KEY `fk_vital_signs_record_id`,
  DROP FOREIGN KEY `fk_vital_signs_recorded_by`;

ALTER TABLE `threshold_alerts`
  DROP FOREIGN KEY `fk_threshold_alerts_vital_sign_id`,
  DROP FOREIGN KEY `fk_threshold_alerts_horse_id`,
  DROP FOREIGN KEY `fk_threshold_alerts_handled_by`;

ALTER TABLE `incidents`
  DROP FOREIGN KEY `fk_incidents_horse_id`,
  DROP FOREIGN KEY `fk_incidents_reported_by`,
  DROP FOREIGN KEY `fk_incidents_handled_by`;

ALTER TABLE `incident_photos`
  DROP FOREIGN KEY `fk_incident_photos_incident_id`;

ALTER TABLE `medical_records`
  DROP FOREIGN KEY `fk_medical_records_horse_id`,
  DROP FOREIGN KEY `fk_medical_records_vet_id`,
  DROP FOREIGN KEY `fk_medical_records_incident_id`;

ALTER TABLE `medical_followups`
  DROP FOREIGN KEY `fk_medical_followups_record_id`,
  DROP FOREIGN KEY `fk_medical_followups_vet_id`;

ALTER TABLE `prescriptions`
  DROP FOREIGN KEY `fk_prescriptions_record_id`,
  DROP FOREIGN KEY `fk_prescriptions_supply_id`;

ALTER TABLE `training_locks`
  DROP FOREIGN KEY `fk_training_locks_horse_id`,
  DROP FOREIGN KEY `fk_training_locks_record_id`,
  DROP FOREIGN KEY `fk_training_locks_placed_by`,
  DROP FOREIGN KEY `fk_training_locks_lifted_by`;

ALTER TABLE `preventive_care`
  DROP FOREIGN KEY `fk_preventive_care_horse_id`,
  DROP FOREIGN KEY `fk_preventive_care_done_by`;

ALTER TABLE `diet_plans`
  DROP FOREIGN KEY `fk_diet_plans_horse_id`,
  DROP FOREIGN KEY `fk_diet_plans_proposed_by`,
  DROP FOREIGN KEY `fk_diet_plans_approved_by`;

ALTER TABLE `diet_items`
  DROP FOREIGN KEY `fk_diet_items_diet_plan_id`,
  DROP FOREIGN KEY `fk_diet_items_supply_id`;

ALTER TABLE `care_tasks`
  DROP FOREIGN KEY `fk_care_tasks_horse_id`,
  DROP FOREIGN KEY `fk_care_tasks_groom_id`,
  DROP FOREIGN KEY `fk_care_tasks_created_by`;

ALTER TABLE `care_task_items`
  DROP FOREIGN KEY `fk_care_task_items_care_task_id`,
  DROP FOREIGN KEY `fk_care_task_items_supply_id`;

ALTER TABLE `supply_stocks`
  DROP FOREIGN KEY `fk_supply_stocks_supply_id`,
  DROP FOREIGN KEY `fk_supply_stocks_area_id`;

ALTER TABLE `supply_transactions`
  DROP FOREIGN KEY `fk_supply_transactions_supply_id`,
  DROP FOREIGN KEY `fk_supply_transactions_area_id`,
  DROP FOREIGN KEY `fk_supply_transactions_horse_id`,
  DROP FOREIGN KEY `fk_supply_transactions_created_by`;

ALTER TABLE `stock_counts`
  DROP FOREIGN KEY `fk_stock_counts_area_id`,
  DROP FOREIGN KEY `fk_stock_counts_counted_by`;

ALTER TABLE `stock_count_items`
  DROP FOREIGN KEY `fk_stock_count_items_stock_count_id`,
  DROP FOREIGN KEY `fk_stock_count_items_supply_id`;

ALTER TABLE `supply_requests`
  DROP FOREIGN KEY `fk_supply_requests_supply_id`,
  DROP FOREIGN KEY `fk_supply_requests_area_id`,
  DROP FOREIGN KEY `fk_supply_requests_requested_by`,
  DROP FOREIGN KEY `fk_supply_requests_decided_by`;

ALTER TABLE `race_entries`
  DROP FOREIGN KEY `fk_race_entries_race_id`,
  DROP FOREIGN KEY `fk_race_entries_horse_id`,
  DROP FOREIGN KEY `fk_race_entries_registered_by`;

ALTER TABLE `cost_entries`
  DROP FOREIGN KEY `fk_cost_entries_horse_id`,
  DROP FOREIGN KEY `fk_cost_entries_invoice_line_id`;

ALTER TABLE `invoices`
  DROP FOREIGN KEY `fk_invoices_owner_id`,
  DROP FOREIGN KEY `fk_invoices_issued_by`;

ALTER TABLE `invoice_lines`
  DROP FOREIGN KEY `fk_invoice_lines_invoice_id`,
  DROP FOREIGN KEY `fk_invoice_lines_horse_id`;

ALTER TABLE `payments`
  DROP FOREIGN KEY `fk_payments_invoice_id`,
  DROP FOREIGN KEY `fk_payments_recorded_by`;

ALTER TABLE `payment_orders`
  DROP FOREIGN KEY `fk_payment_orders_invoice_id`,
  DROP FOREIGN KEY `fk_payment_orders_payment_id`;

ALTER TABLE `notifications`
  DROP FOREIGN KEY `fk_notifications_user_id`;

ALTER TABLE `audit_logs`
  DROP FOREIGN KEY `fk_audit_logs_user_id`;
