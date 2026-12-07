-- =====================================================================================
-- RTMS – Dữ liệu mẫu cho Flow 01 (đăng ký chủ ngựa và nhập chuồng)
--
-- Cách dùng:
--   1. Chạy app ít nhất một lần (Hibernate tạo bảng, seed role + admin + tài khoản demo + khu/ô chuồng).
--   2. mysql -u root -p rtms < db/sample-data.sql
--
-- Chạy lại nhiều lần được: script xoá dữ liệu mẫu cũ (email @sample.rtms.vn, microchip 704…,
-- số đăng ký SMP-…) rồi tạo lại. Không đụng tới dữ liệu khác.
-- Cần tài khoản demo vet@rtms.local và ô chuồng A-01, A-02, B-01 (app.seed.demo-data = true).
--
-- Tài khoản mẫu (mật khẩu Demo@123): manager@sample.rtms.vn (Quản lý),
--   owner.an / owner.binh / owner.cuong / owner.dung @sample.rtms.vn (Chủ ngựa); bác sĩ thú y dùng vet@rtms.local
-- Mã xác minh email của owner.dung@sample.rtms.vn: 123456
-- =====================================================================================

SET NAMES utf8mb4;
START TRANSACTION;

-- ---------------------------------------------------------------- Xoá dữ liệu mẫu cũ
CREATE TEMPORARY TABLE tmp_sample_horses AS
SELECT id FROM horses
WHERE microchip_id LIKE '704%' OR registration_no LIKE 'SMP-%'
   OR owner_id IN (SELECT id FROM users WHERE email LIKE '%@sample.rtms.vn');

DELETE d FROM admission_documents d
  JOIN horse_admissions a ON a.id = d.admission_id
 WHERE a.horse_id IN (SELECT id FROM tmp_sample_horses);
CREATE TEMPORARY TABLE tmp_sample_exams AS
SELECT exam_record_id AS id FROM horse_admissions
 WHERE horse_id IN (SELECT id FROM tmp_sample_horses) AND exam_record_id IS NOT NULL;
DELETE FROM horse_admissions WHERE horse_id IN (SELECT id FROM tmp_sample_horses);
DELETE FROM medical_records WHERE id IN (SELECT id FROM tmp_sample_exams)
   OR horse_id IN (SELECT id FROM tmp_sample_horses);
UPDATE horses SET sire_id = NULL, dam_id = NULL WHERE id IN (SELECT id FROM tmp_sample_horses);
DELETE FROM horses WHERE id IN (SELECT id FROM tmp_sample_horses);
DELETE FROM notifications WHERE user_id IN (SELECT id FROM users WHERE email LIKE '%@sample.rtms.vn');
DELETE FROM audit_logs WHERE user_id IN (SELECT id FROM users WHERE email LIKE '%@sample.rtms.vn');
DELETE FROM email_verifications WHERE user_id IN (SELECT id FROM users WHERE email LIKE '%@sample.rtms.vn');
DELETE FROM owner_profiles WHERE user_id IN (SELECT id FROM users WHERE email LIKE '%@sample.rtms.vn');
DELETE FROM users WHERE email LIKE '%@sample.rtms.vn';
DROP TEMPORARY TABLE tmp_sample_exams;
DROP TEMPORARY TABLE tmp_sample_horses;

-- ---------------------------------------------------------------- Tham chiếu có sẵn
SET @pwd        = '$2a$10$D/MdyeLZIaEU0ckfbQmVZuxFeJQmMvgQ6Lw8tnM9dufXA1SKD8Voq'; -- Demo@123
SET @owner_role = (SELECT id FROM roles WHERE code = 'HORSE_OWNER');
SET @manager_role = (SELECT id FROM roles WHERE code = 'CLUB_MANAGER');
SET @vet        = (SELECT id FROM users WHERE email = 'vet@rtms.local');
SET @stall_a01  = (SELECT id FROM stalls WHERE code = 'A-01');
SET @stall_a02  = (SELECT id FROM stalls WHERE code = 'A-02');
SET @stall_b01  = (SELECT id FROM stalls WHERE code = 'B-01');
SET @now        = NOW(6);

-- ---------------------------------------------------------------- Quản lý mẫu (không cần đổi mật khẩu, để thử phía Quản lý)
INSERT INTO users (role_id, full_name, email, phone, password_hash, is_active, email_verified,
                   must_change_password, failed_login_count, created_at, updated_at)
VALUES (@manager_role, 'Quản lý Mẫu', 'manager@sample.rtms.vn', '0900000999', @pwd, 1, 1, 0, 0, @now, @now);
SET @manager = (SELECT id FROM users WHERE email = 'manager@sample.rtms.vn');

-- ---------------------------------------------------------------- Chủ ngựa
INSERT INTO users (role_id, full_name, email, phone, password_hash, is_active, email_verified,
                   must_change_password, failed_login_count, created_at, updated_at)
VALUES (@owner_role, 'Nguyễn Văn An',  'owner.an@sample.rtms.vn',    '0901111001', @pwd, 1, 1, 0, 0, @now - INTERVAL 90 DAY, @now),
       (@owner_role, 'Trần Thị Bình',  'owner.binh@sample.rtms.vn',  '0902222002', @pwd, 1, 1, 0, 0, @now - INTERVAL 75 DAY, @now),
       (@owner_role, 'Lê Minh Cường',  'owner.cuong@sample.rtms.vn', '0903333003', @pwd, 1, 1, 0, 0, @now - INTERVAL 3 DAY,  @now),
       (@owner_role, 'Phạm Thu Dung',  'owner.dung@sample.rtms.vn',  '0904444004', @pwd, 1, 0, 0, 0, @now - INTERVAL 1 HOUR, @now);

SET @an    = (SELECT id FROM users WHERE email = 'owner.an@sample.rtms.vn');
SET @binh  = (SELECT id FROM users WHERE email = 'owner.binh@sample.rtms.vn');
SET @cuong = (SELECT id FROM users WHERE email = 'owner.cuong@sample.rtms.vn');
SET @dung  = (SELECT id FROM users WHERE email = 'owner.dung@sample.rtms.vn');

-- An, Bình đã điền hồ sơ; Cường chưa điền (để thử luật "phải có hồ sơ trước khi nộp").
INSERT INTO owner_profiles (user_id, address, citizen_id, tax_code)
VALUES (@an,   '12 Nguyễn Huệ, Phường Bến Nghé, Quận 1, TP.HCM', '079090001234', NULL),
       (@binh, '45 Trần Phú, Phường 4, Quận 5, TP.HCM',          NULL,           '0312345678');

-- Dung chưa xác minh email: mã 123456, còn hạn 23 giờ, gửi cách đây 1 giờ.
INSERT INTO email_verifications (user_id, code_hash, expires_at, attempts, resend_count, sent_at, verified_at)
VALUES (@dung, '$2a$10$8IzWdqiAjeXS51QBpTUxk.CjNxM3tLfuAouyKA0w2Agvk1objhdwq',
        @now + INTERVAL 23 HOUR, 0, 1, @now - INTERVAL 1 HOUR, NULL);

-- ---------------------------------------------------------------- Ngựa bố/mẹ ngoài câu lạc bộ (External)
INSERT INTO horses (name, sex, registration_no, is_external, is_training_locked, life_status, created_at, updated_at)
VALUES ('Northern Star', 'MALE',   'SMP-AUS-1998-0012', 1, 0, 'EXTERNAL', @now, @now),
       ('Silver Wind',   'FEMALE', 'SMP-NZ-2001-0345',  1, 0, 'EXTERNAL', @now, @now),
       ('Golden Sun',    'MALE',   'SMP-JPN-2005-0777', 1, 0, 'EXTERNAL', @now, @now),
       ('Moon Lady',     'FEMALE', 'SMP-IRE-2003-0088', 1, 0, 'EXTERNAL', @now, @now);

SET @northern = (SELECT id FROM horses WHERE registration_no = 'SMP-AUS-1998-0012');
SET @silver   = (SELECT id FROM horses WHERE registration_no = 'SMP-NZ-2001-0345');
SET @golden   = (SELECT id FROM horses WHERE registration_no = 'SMP-JPN-2005-0777');
SET @moon     = (SELECT id FROM horses WHERE registration_no = 'SMP-IRE-2003-0088');

-- ---------------------------------------------------------------- Ngựa của chủ
-- microchip 704… để nhận biết dữ liệu mẫu
INSERT INTO horses (name, birth_date, sex, color, microchip_id, registration_no, sire_id, dam_id, is_external,
                    owner_id, stall_id, weight_kg, health_status, is_training_locked, life_status, admitted_at,
                    created_at, updated_at)
VALUES
-- Đã nhận vào chuồng
('Sấm Sét',   '2020-04-12', 'MALE',    'Hồng mã', '704000000000101', 'VN-2020-0101', @northern, @silver, 0, @an,   @stall_a01, 485.0, 'ELIGIBLE',   0, 'ACTIVE', CURDATE() - INTERVAL 60 DAY, @now - INTERVAL 70 DAY, @now),
('Bạch Long', '2019-09-03', 'GELDING', 'Trắng',   '704000000000102', 'VN-2019-0102', NULL,      NULL,    0, @an,   @stall_a02, 502.5, 'MONITORING', 0, 'ACTIVE', CURDATE() - INTERVAL 20 DAY, @now - INTERVAL 30 DAY, @now),
('Hoàng Kim', '2021-01-20', 'FEMALE',  'Vàng',    '704000000000103', 'VN-2021-0103', @golden,   @moon,   0, @binh, @stall_b01, 455.0, 'ELIGIBLE',   0, 'ACTIVE', CURDATE() - INTERVAL 45 DAY, @now - INTERVAL 55 DAY, @now),
-- Đang chờ nhập chuồng
('Phong Vân', '2021-06-08', 'MALE',    'Nâu',     '704000000000104', 'VN-2021-0104', @northern, @moon,   0, @binh, NULL, NULL, NULL, 0, 'PENDING_ADMISSION', NULL, @now - INTERVAL 10 DAY, @now),
('Thiên Mã',  '2022-02-14', 'MALE',    'Đen',     '704000000000105', NULL,           @golden,   NULL,    0, @an,   NULL, NULL, NULL, 0, 'PENDING_ADMISSION', NULL, @now - INTERVAL 2 DAY,  @now),
('Hắc Phong', '2020-11-30', 'GELDING', 'Đen',     '704000000000106', 'VN-2020-0106', NULL,      @silver, 0, @binh, NULL, NULL, NULL, 0, 'PENDING_ADMISSION', NULL, @now - INTERVAL 8 DAY,  @now),
('Tia Chớp',  '2022-05-05', 'FEMALE',  'Hồng mã', '704000000000107', NULL,           NULL,      NULL,    0, @cuong,NULL, NULL, NULL, 0, 'PENDING_ADMISSION', NULL, @now - INTERVAL 1 DAY,  @now),
('Lục Bảo',   '2018-03-22', 'MALE',    'Xám',     '704000000000108', 'VN-2018-0108', NULL,      NULL,    0, @an,   NULL, NULL, NULL, 0, 'PENDING_ADMISSION', NULL, @now - INTERVAL 25 DAY, @now);

-- Mã ngựa HR-0001… như app sinh (theo id)
UPDATE horses SET code = CONCAT('HR-', LPAD(id, 4, '0'))
 WHERE code IS NULL AND (microchip_id LIKE '704%' OR registration_no LIKE 'SMP-%');

SET @sam_set   = (SELECT id FROM horses WHERE microchip_id = '704000000000101');
SET @bach_long = (SELECT id FROM horses WHERE microchip_id = '704000000000102');
SET @hoang_kim = (SELECT id FROM horses WHERE microchip_id = '704000000000103');
SET @phong_van = (SELECT id FROM horses WHERE microchip_id = '704000000000104');
SET @thien_ma  = (SELECT id FROM horses WHERE microchip_id = '704000000000105');
SET @hac_phong = (SELECT id FROM horses WHERE microchip_id = '704000000000106');
SET @tia_chop  = (SELECT id FROM horses WHERE microchip_id = '704000000000107');
SET @luc_bao   = (SELECT id FROM horses WHERE microchip_id = '704000000000108');

-- ---------------------------------------------------------------- Kết quả khám nhập chuồng
INSERT INTO medical_records (horse_id, vet_id, exam_date, symptoms, diagnosis, health_status_after, fit_for_training, exam_fee, exam_type, approved_for_admission)
VALUES (@sam_set,   @vet, @now - INTERVAL 60 DAY, NULL, 'Khoẻ mạnh, tim phổi bình thường.', 'ELIGIBLE', 1, 500000, 'ADMISSION', 1),
       (@bach_long, @vet, @now - INTERVAL 20 DAY, 'Hơi gầy, ăn chậm.', 'Theo dõi dinh dưỡng 2 tuần.', 'MONITORING', 1, 500000, 'ADMISSION', 1),
       (@hoang_kim, @vet, @now - INTERVAL 45 DAY, NULL, 'Khoẻ mạnh.', 'ELIGIBLE', 1, 500000, 'ADMISSION', 1);
SET @exam_sam   = (SELECT id FROM medical_records WHERE horse_id = @sam_set);
SET @exam_bach  = (SELECT id FROM medical_records WHERE horse_id = @bach_long);
SET @exam_hoang = (SELECT id FROM medical_records WHERE horse_id = @hoang_kim);

-- ---------------------------------------------------------------- Hồ sơ nhập chuồng (đủ 6 trạng thái)
INSERT INTO horse_admissions (horse_id, status, submitted_at, reviewed_by, return_reason, arrival_date, papers_checked,
                              exam_record_id, decided_by, decided_at, decision_reason, created_at, updated_at)
VALUES
(@sam_set,   'ADMITTED',  @now - INTERVAL 68 DAY, @manager, NULL, CURDATE() - INTERVAL 60 DAY, 1, @exam_sam,   @manager, @now - INTERVAL 60 DAY, NULL, @now - INTERVAL 70 DAY, @now),
(@bach_long, 'ADMITTED',  @now - INTERVAL 28 DAY, @manager, NULL, CURDATE() - INTERVAL 20 DAY, 1, @exam_bach,  @manager, @now - INTERVAL 20 DAY, NULL, @now - INTERVAL 30 DAY, @now),
(@hoang_kim, 'ADMITTED',  @now - INTERVAL 52 DAY, @manager, NULL, CURDATE() - INTERVAL 45 DAY, 1, @exam_hoang, @manager, @now - INTERVAL 45 DAY, NULL, @now - INTERVAL 55 DAY, @now),
-- Hẹn đến hôm nay: Quản lý đối chiếu giấy tờ, Bác sĩ khám, rồi nhận ngựa
(@phong_van, 'SCHEDULED', @now - INTERVAL 7 DAY,  @manager, NULL, CURDATE(), 0, NULL, NULL, NULL, NULL, @now - INTERVAL 10 DAY, @now),
-- Chờ Quản lý duyệt
(@thien_ma,  'SUBMITTED', @now - INTERVAL 1 DAY,  NULL, NULL, NULL, 0, NULL, NULL, NULL, NULL, @now - INTERVAL 2 DAY, @now),
-- Bị trả lại: chủ ngựa sửa rồi nộp lại
(@hac_phong, 'RETURNED',  @now - INTERVAL 6 DAY,  @manager, 'Ảnh giấy đăng ký bị mờ, vui lòng chụp lại rõ số đăng ký.', NULL, 0, NULL, NULL, NULL, NULL, @now - INTERVAL 8 DAY, @now),
-- Nháp, chủ chưa điền hồ sơ cá nhân
(@tia_chop,  'DRAFT',     NULL, NULL, NULL, NULL, 0, NULL, NULL, NULL, NULL, @now - INTERVAL 1 DAY, @now),
-- Bị từ chối
(@luc_bao,   'REJECTED',  @now - INTERVAL 24 DAY, @manager, NULL, CURDATE() - INTERVAL 18 DAY, 0, NULL, @manager, @now - INTERVAL 18 DAY, 'Số microchip trên ngựa không khớp với giấy tờ.', @now - INTERVAL 25 DAY, @now);

-- ---------------------------------------------------------------- Giấy tờ (file mẫu nằm ở uploads/sample/)
INSERT INTO admission_documents (admission_id, doc_type, file_url, original_name, content_type, uploaded_at)
SELECT a.id, d.doc_type, d.file_url, d.original_name, d.content_type, a.created_at + INTERVAL 1 HOUR
  FROM horse_admissions a
  JOIN horses h ON h.id = a.horse_id
  JOIN (SELECT 'REGISTRATION_PAPER' doc_type, 'sample/giay-dang-ky.png' file_url, 'giay-dang-ky.png' original_name, 'image/png' content_type
        UNION ALL
        SELECT 'VACCINATION_BOOK', 'sample/so-tiem-phong.pdf', 'so-tiem-phong.pdf', 'application/pdf') d
 WHERE h.microchip_id LIKE '704%' AND a.status <> 'DRAFT';

-- ---------------------------------------------------------------- Thông báo
INSERT INTO notifications (user_id, title, content, link, is_read, created_at)
VALUES (@an,   'Ngựa đã được nhận vào câu lạc bộ', 'Ngựa Sấm Sét đã được nhận vào ô chuồng A-01.', '/owner/dossiers', 1, @now - INTERVAL 60 DAY),
       (@an,   'Hồ sơ ngựa bị từ chối', 'Hồ sơ ngựa Lục Bảo bị từ chối: Số microchip trên ngựa không khớp với giấy tờ.', '/owner/dossiers', 0, @now - INTERVAL 18 DAY),
       (@binh, 'Hồ sơ ngựa cần bổ sung', 'Hồ sơ ngựa Hắc Phong được trả lại: Ảnh giấy đăng ký bị mờ, vui lòng chụp lại rõ số đăng ký.', '/owner/dossiers', 0, @now - INTERVAL 5 DAY),
       (@binh, 'Đã hẹn ngày đưa ngựa đến', 'Vui lòng đưa ngựa Phong Vân cùng giấy tờ gốc đến câu lạc bộ hôm nay.', '/owner/dossiers', 0, @now - INTERVAL 6 DAY);

COMMIT;

-- Tóm tắt
SELECT h.code, h.name, u.full_name AS owner, a.status, s.code AS stall, h.health_status
  FROM horses h
  LEFT JOIN users u ON u.id = h.owner_id
  LEFT JOIN horse_admissions a ON a.horse_id = h.id
  LEFT JOIN stalls s ON s.id = h.stall_id
 WHERE h.microchip_id LIKE '704%'
 ORDER BY h.id;
