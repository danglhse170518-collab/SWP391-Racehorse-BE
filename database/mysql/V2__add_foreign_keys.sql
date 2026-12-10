-- RTMS (Racehorse Training & Management System) - MySQL 8.0+
-- V2: add foreign keys (InnoDB creates an index for each one)
-- Kind: schema (DDL). Generated from the SRS database design; do not edit after it has been applied anywhere.

ALTER TABLE `role_permissions`
  ADD CONSTRAINT `fk_role_permissions_role_id` FOREIGN KEY (`role_id`) REFERENCES `roles` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_role_permissions_permission_id` FOREIGN KEY (`permission_id`) REFERENCES `permissions` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `users`
  ADD CONSTRAINT `fk_users_role_id` FOREIGN KEY (`role_id`) REFERENCES `roles` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `staff_profiles`
  ADD CONSTRAINT `fk_staff_profiles_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `owner_profiles`
  ADD CONSTRAINT `fk_owner_profiles_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `email_verifications`
  ADD CONSTRAINT `fk_email_verifications_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `password_reset_codes`
  ADD CONSTRAINT `fk_password_reset_codes_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `stalls`
  ADD CONSTRAINT `fk_stalls_area_id` FOREIGN KEY (`area_id`) REFERENCES `stable_areas` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_stalls_groom_id` FOREIGN KEY (`groom_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `stall_assignments`
  ADD CONSTRAINT `fk_stall_assignments_horse_id` FOREIGN KEY (`horse_id`) REFERENCES `horses` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_stall_assignments_stall_id` FOREIGN KEY (`stall_id`) REFERENCES `stalls` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_stall_assignments_moved_by` FOREIGN KEY (`moved_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `horse_admissions`
  ADD CONSTRAINT `fk_horse_admissions_horse_id` FOREIGN KEY (`horse_id`) REFERENCES `horses` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_horse_admissions_reviewed_by` FOREIGN KEY (`reviewed_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_horse_admissions_reserved_stall_id` FOREIGN KEY (`reserved_stall_id`) REFERENCES `stalls` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_horse_admissions_exam_record_id` FOREIGN KEY (`exam_record_id`) REFERENCES `medical_records` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_horse_admissions_decided_by` FOREIGN KEY (`decided_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `previous_race_records`
  ADD CONSTRAINT `fk_previous_race_records_horse_id` FOREIGN KEY (`horse_id`) REFERENCES `horses` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `admission_documents`
  ADD CONSTRAINT `fk_admission_documents_admission_id` FOREIGN KEY (`admission_id`) REFERENCES `horse_admissions` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `horses`
  ADD CONSTRAINT `fk_horses_sire_id` FOREIGN KEY (`sire_id`) REFERENCES `horses` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_horses_dam_id` FOREIGN KEY (`dam_id`) REFERENCES `horses` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_horses_owner_id` FOREIGN KEY (`owner_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_horses_trainer_id` FOREIGN KEY (`trainer_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_horses_vet_id` FOREIGN KEY (`vet_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_horses_stall_id` FOREIGN KEY (`stall_id`) REFERENCES `stalls` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `training_plans`
  ADD CONSTRAINT `fk_training_plans_horse_id` FOREIGN KEY (`horse_id`) REFERENCES `horses` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_training_plans_trainer_id` FOREIGN KEY (`trainer_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_training_plans_template_id` FOREIGN KEY (`template_id`) REFERENCES `training_plan_templates` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `training_sessions`
  ADD CONSTRAINT `fk_training_sessions_plan_id` FOREIGN KEY (`plan_id`) REFERENCES `training_plans` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_training_sessions_groom_id` FOREIGN KEY (`groom_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `session_videos`
  ADD CONSTRAINT `fk_session_videos_session_id` FOREIGN KEY (`session_id`) REFERENCES `training_sessions` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `vital_signs`
  ADD CONSTRAINT `fk_vital_signs_session_id` FOREIGN KEY (`session_id`) REFERENCES `training_sessions` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_vital_signs_record_id` FOREIGN KEY (`record_id`) REFERENCES `medical_records` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_vital_signs_recorded_by` FOREIGN KEY (`recorded_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `threshold_alerts`
  ADD CONSTRAINT `fk_threshold_alerts_vital_sign_id` FOREIGN KEY (`vital_sign_id`) REFERENCES `vital_signs` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_threshold_alerts_horse_id` FOREIGN KEY (`horse_id`) REFERENCES `horses` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_threshold_alerts_handled_by` FOREIGN KEY (`handled_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `incidents`
  ADD CONSTRAINT `fk_incidents_horse_id` FOREIGN KEY (`horse_id`) REFERENCES `horses` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_incidents_reported_by` FOREIGN KEY (`reported_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_incidents_handled_by` FOREIGN KEY (`handled_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `incident_photos`
  ADD CONSTRAINT `fk_incident_photos_incident_id` FOREIGN KEY (`incident_id`) REFERENCES `incidents` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `medical_records`
  ADD CONSTRAINT `fk_medical_records_horse_id` FOREIGN KEY (`horse_id`) REFERENCES `horses` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_medical_records_vet_id` FOREIGN KEY (`vet_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_medical_records_incident_id` FOREIGN KEY (`incident_id`) REFERENCES `incidents` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `medical_followups`
  ADD CONSTRAINT `fk_medical_followups_record_id` FOREIGN KEY (`record_id`) REFERENCES `medical_records` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_medical_followups_vet_id` FOREIGN KEY (`vet_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `prescriptions`
  ADD CONSTRAINT `fk_prescriptions_record_id` FOREIGN KEY (`record_id`) REFERENCES `medical_records` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_prescriptions_supply_id` FOREIGN KEY (`supply_id`) REFERENCES `supplies` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `training_locks`
  ADD CONSTRAINT `fk_training_locks_horse_id` FOREIGN KEY (`horse_id`) REFERENCES `horses` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_training_locks_record_id` FOREIGN KEY (`record_id`) REFERENCES `medical_records` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_training_locks_placed_by` FOREIGN KEY (`placed_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_training_locks_lifted_by` FOREIGN KEY (`lifted_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `preventive_care`
  ADD CONSTRAINT `fk_preventive_care_horse_id` FOREIGN KEY (`horse_id`) REFERENCES `horses` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_preventive_care_done_by` FOREIGN KEY (`done_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `diet_plans`
  ADD CONSTRAINT `fk_diet_plans_horse_id` FOREIGN KEY (`horse_id`) REFERENCES `horses` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_diet_plans_proposed_by` FOREIGN KEY (`proposed_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_diet_plans_approved_by` FOREIGN KEY (`approved_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `diet_items`
  ADD CONSTRAINT `fk_diet_items_diet_plan_id` FOREIGN KEY (`diet_plan_id`) REFERENCES `diet_plans` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_diet_items_supply_id` FOREIGN KEY (`supply_id`) REFERENCES `supplies` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `care_tasks`
  ADD CONSTRAINT `fk_care_tasks_horse_id` FOREIGN KEY (`horse_id`) REFERENCES `horses` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_care_tasks_groom_id` FOREIGN KEY (`groom_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_care_tasks_created_by` FOREIGN KEY (`created_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `care_task_items`
  ADD CONSTRAINT `fk_care_task_items_care_task_id` FOREIGN KEY (`care_task_id`) REFERENCES `care_tasks` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_care_task_items_supply_id` FOREIGN KEY (`supply_id`) REFERENCES `supplies` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `supply_stocks`
  ADD CONSTRAINT `fk_supply_stocks_supply_id` FOREIGN KEY (`supply_id`) REFERENCES `supplies` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_supply_stocks_area_id` FOREIGN KEY (`area_id`) REFERENCES `stable_areas` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `supply_transactions`
  ADD CONSTRAINT `fk_supply_transactions_supply_id` FOREIGN KEY (`supply_id`) REFERENCES `supplies` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_supply_transactions_area_id` FOREIGN KEY (`area_id`) REFERENCES `stable_areas` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_supply_transactions_horse_id` FOREIGN KEY (`horse_id`) REFERENCES `horses` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_supply_transactions_created_by` FOREIGN KEY (`created_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `stock_counts`
  ADD CONSTRAINT `fk_stock_counts_area_id` FOREIGN KEY (`area_id`) REFERENCES `stable_areas` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_stock_counts_counted_by` FOREIGN KEY (`counted_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `stock_count_items`
  ADD CONSTRAINT `fk_stock_count_items_stock_count_id` FOREIGN KEY (`stock_count_id`) REFERENCES `stock_counts` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_stock_count_items_supply_id` FOREIGN KEY (`supply_id`) REFERENCES `supplies` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `supply_requests`
  ADD CONSTRAINT `fk_supply_requests_supply_id` FOREIGN KEY (`supply_id`) REFERENCES `supplies` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_supply_requests_area_id` FOREIGN KEY (`area_id`) REFERENCES `stable_areas` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_supply_requests_requested_by` FOREIGN KEY (`requested_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_supply_requests_decided_by` FOREIGN KEY (`decided_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `race_entries`
  ADD CONSTRAINT `fk_race_entries_race_id` FOREIGN KEY (`race_id`) REFERENCES `races` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_race_entries_horse_id` FOREIGN KEY (`horse_id`) REFERENCES `horses` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_race_entries_registered_by` FOREIGN KEY (`registered_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `cost_entries`
  ADD CONSTRAINT `fk_cost_entries_horse_id` FOREIGN KEY (`horse_id`) REFERENCES `horses` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_cost_entries_invoice_line_id` FOREIGN KEY (`invoice_line_id`) REFERENCES `invoice_lines` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `invoices`
  ADD CONSTRAINT `fk_invoices_owner_id` FOREIGN KEY (`owner_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_invoices_issued_by` FOREIGN KEY (`issued_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `invoice_lines`
  ADD CONSTRAINT `fk_invoice_lines_invoice_id` FOREIGN KEY (`invoice_id`) REFERENCES `invoices` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_invoice_lines_horse_id` FOREIGN KEY (`horse_id`) REFERENCES `horses` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `payments`
  ADD CONSTRAINT `fk_payments_invoice_id` FOREIGN KEY (`invoice_id`) REFERENCES `invoices` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_payments_recorded_by` FOREIGN KEY (`recorded_by`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `payment_orders`
  ADD CONSTRAINT `fk_payment_orders_invoice_id` FOREIGN KEY (`invoice_id`) REFERENCES `invoices` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  ADD CONSTRAINT `fk_payment_orders_payment_id` FOREIGN KEY (`payment_id`) REFERENCES `payments` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `notifications`
  ADD CONSTRAINT `fk_notifications_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE `audit_logs`
  ADD CONSTRAINT `fk_audit_logs_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT;
