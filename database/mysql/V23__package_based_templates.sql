-- Mẫu giáo án theo gói dịch vụ: phase không còn bắt buộc, thêm gói và cờ hồi phục (BR-61).
ALTER TABLE training_plan_templates
    ADD COLUMN service_package VARCHAR(20) NULL,
    ADD COLUMN recovery TINYINT(1) NOT NULL DEFAULT 0,
    MODIFY COLUMN phase VARCHAR(20) NULL;

ALTER TABLE training_plans
    MODIFY COLUMN phase VARCHAR(20) NULL;

-- CHECK cũ chỉ liệt kê giá trị; viết lại cho rõ phase có thể null.
ALTER TABLE training_plan_templates DROP CHECK ck_training_plan_templates_1;
ALTER TABLE training_plan_templates
    ADD CONSTRAINT ck_training_plan_templates_1 CHECK (phase IS NULL OR phase IN ('BASE','BUILD','PEAK','TAPER','RECOVERY')),
    ADD CONSTRAINT ck_training_plan_templates_pkg CHECK (service_package IS NULL OR service_package IN ('BASIC','ADVANCED'));

ALTER TABLE training_plans DROP CHECK ck_training_plans_1;
ALTER TABLE training_plans
    ADD CONSTRAINT ck_training_plans_1 CHECK (phase IS NULL OR phase IN ('BASE','BUILD','PEAK','TAPER','RECOVERY'));

-- Mẫu giai đoạn Hồi phục cũ giữ vai trò mẫu hồi phục. Gói của mẫu cũ để NULL, HLV tự chọn.
UPDATE training_plan_templates SET recovery = 1 WHERE phase = 'RECOVERY';
