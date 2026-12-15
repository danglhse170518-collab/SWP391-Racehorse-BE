-- Gói dịch vụ: giá demo thấp, Club Manager chỉnh qua PUT /api/packages/settings; cả hai gói đều đăng ký đua.
-- Sau khi được nhận, chủ ngựa chọn gói và thanh toán tháng đầu trong package.payment_due_days ngày;
-- quá hạn hệ thống hủy ngựa khỏi CLB (life_status = UNPAID, departure_type = UNPAID).
-- Database tạo trước đó nhận cột này từ Hibernate ddl-auto=update (xem CONTRIBUTING 6a).
ALTER TABLE horses ADD COLUMN package_due_date DATE NULL COMMENT 'Hạn chọn gói và thanh toán tháng đầu; NULL khi đã trả';

UPDATE system_settings SET setting_value = '12000', description = 'Basic package monthly fee (VND): board, care, races, limited sessions a week'
 WHERE setting_key = 'fee.package.basic_monthly_vnd' AND setting_value IN ('6000000', '60000', '10000');
UPDATE system_settings SET setting_value = '20000', description = 'Advanced package monthly fee (VND): board, care, races, unlimited sessions'
 WHERE setting_key = 'fee.package.advanced_monthly_vnd' AND setting_value IN ('10000000', '100000', '15000');
INSERT INTO system_settings (setting_key, setting_value, description)
SELECT 'package.payment_due_days', '3', 'Days an owner has to choose a package and pay the first month'
 WHERE NOT EXISTS (SELECT 1 FROM system_settings WHERE setting_key = 'package.payment_due_days');

-- Gói cơ bản: chỉ tập cường độ Nhẹ/Vừa và tối đa N giải đua mỗi tháng; gói nâng cao không giới hạn.
INSERT INTO system_settings (setting_key, setting_value, description)
SELECT 'package.basic.max_races_per_month', '1', 'Most races a month for a Basic package horse'
 WHERE NOT EXISTS (SELECT 1 FROM system_settings WHERE setting_key = 'package.basic.max_races_per_month');

-- Gói cơ bản khám định kỳ cách nhau ít nhất N ngày (gói nâng cao khám mọi đợt của khu, đã gồm phí khám).
INSERT INTO system_settings (setting_key, setting_value, description)
SELECT 'package.basic.routine_exam_gap_days', '28', 'Fewest days between routine exams of a Basic package horse'
 WHERE NOT EXISTS (SELECT 1 FROM system_settings WHERE setting_key = 'package.basic.routine_exam_gap_days');
