-- RTMS - V4: Flow 02 (training plans). Safe to run more than once.
-- The new nullable columns (training_plans.closed_at, training_plans.created_at, training_sessions.completed_at,
-- training_sessions.cancel_reason) are already in V1; a database created before them gets them
-- from Hibernate ddl-auto=update (see CONTRIBUTING 6a).

INSERT IGNORE INTO `system_settings` (`setting_key`, `setting_value`, `description`) VALUES
  ('plan.low_rating_avg', '2.5', 'BR-62 average of the last 3 session ratings at or below which a lower phase is suggested');
