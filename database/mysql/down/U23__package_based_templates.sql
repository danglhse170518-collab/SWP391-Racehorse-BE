-- Quay lại phase bắt buộc: mẫu/giáo án không có phase được gán BASE (hoặc RECOVERY nếu là mẫu hồi phục).
UPDATE training_plan_templates SET phase = CASE WHEN recovery = 1 THEN 'RECOVERY' ELSE 'BASE' END WHERE phase IS NULL;
UPDATE training_plans SET phase = 'BASE' WHERE phase IS NULL;

ALTER TABLE training_plans DROP CHECK ck_training_plans_1;
ALTER TABLE training_plans MODIFY COLUMN phase VARCHAR(20) NOT NULL;
ALTER TABLE training_plans
    ADD CONSTRAINT ck_training_plans_1 CHECK (phase IN ('BASE','BUILD','PEAK','TAPER','RECOVERY'));

ALTER TABLE training_plan_templates DROP CHECK ck_training_plan_templates_pkg;
ALTER TABLE training_plan_templates DROP CHECK ck_training_plan_templates_1;
ALTER TABLE training_plan_templates
    DROP COLUMN service_package,
    DROP COLUMN recovery,
    MODIFY COLUMN phase VARCHAR(20) NOT NULL;
ALTER TABLE training_plan_templates
    ADD CONSTRAINT ck_training_plan_templates_1 CHECK (phase IN ('BASE','BUILD','PEAK','TAPER','RECOVERY'));
