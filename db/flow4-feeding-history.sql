-- =====================================================================================
-- RTMS – Dữ liệu mẫu Flow 04: các bữa ĐÃ CHO ĂN của ngựa demo
--
-- Tạo lịch sử cho ăn từ ngày ngựa nhập chuồng (tối đa 60 ngày gần nhất) đến hết hôm qua, để chủ ngựa xem
-- bữa ăn theo ngày, tuần, tháng. Phần lớn bữa ăn đủ; có vài bữa ăn lệch (kèm lý do) và vài bữa bị lỡ.
--
-- Cách dùng:
--   1. Chạy app ít nhất một lần (app.seed.demo-data = true) để có ngựa demo.
--   2. mysql --default-character-set=utf8mb4 -u root -p rtms < db/flow4-feeding-history.sql
--      (hoặc dán cả file vào SQL Editor của TiDB)
--
-- Chỉ đụng tới ngựa demo: mã DEMO-… và RT-…. Chạy lại nhiều lần được: bữa đã có thì không tạo trùng,
-- chạy lại vào ngày sau thì bù thêm các ngày còn thiếu.
-- Bữa của ngày cũ mà app đã sinh nhưng chưa ai xác nhận (Chưa làm / Bỏ lỡ) được chuyển thành đã cho ăn.
-- Bữa Groom đã xác nhận thật và các bữa của HÔM NAY giữ nguyên để còn thử thao tác xác nhận.
-- Ngựa demo chưa có khẩu phần nào thì được thêm khẩu phần mẫu.
-- Không trừ tồn kho, không ghi chi phí, không gửi thông báo.
--
-- Xoá các bữa do file này tạo: xem cuối file.
-- =====================================================================================

SET NAMES utf8mb4;
-- Ngày theo giờ Việt Nam, kể cả khi máy chủ database chạy giờ UTC.
SET @today   = DATE(UTC_TIMESTAMP() + INTERVAL 7 HOUR);
SET @from    = @today - INTERVAL 60 DAY;
-- Bữa do file này tạo được ghi created_by = quản lý; bữa app tự sinh để trống cột này.
SET @manager = (SELECT MIN(u.id) FROM users u JOIN roles r ON r.id = u.role_id WHERE r.code = 'CLUB_MANAGER');

START TRANSACTION;

-- ---------------------------------------------------------------- 1. Thức ăn và khẩu phần mẫu, chỉ thêm khi chưa có
-- Bộ clean-roster không có vật tư nên cần thêm thức ăn. Tồn kho vẫn là 0, nhập kho trong app khi cần.
INSERT INTO supplies (code, name, category, unit, unit_price, min_level, is_active)
SELECT f.code, f.name, 'FEED', 'kg', f.price, f.min_level, 1
  FROM (SELECT 'FEED-OAT' AS code, 'Yến mạch' AS name, 15000 AS price, 50 AS min_level
        UNION ALL SELECT 'FEED-HAY', 'Cỏ khô', 8000, 100
        UNION ALL SELECT 'FEED-BRAN', 'Cám ngựa đua', 20000, 40
        UNION ALL SELECT 'FEED-CARROT', 'Cà rốt', 12000, 20) f
 WHERE NOT EXISTS (SELECT 1 FROM supplies s WHERE s.code = f.code);

INSERT INTO diet_plans (horse_id, proposed_by, approved_by, status, vet_note, valid_from, created_at)
SELECT h.id, h.trainer_id, h.vet_id, 'ACTIVE', 'Khẩu phần mẫu', COALESCE(h.admitted_at, @today), UTC_TIMESTAMP() + INTERVAL 7 HOUR
  FROM horses h
 WHERE (h.code LIKE 'DEMO-%' OR h.code LIKE 'RT-%')
   AND h.life_status = 'ACTIVE' AND h.stall_id IS NOT NULL
   AND h.trainer_id IS NOT NULL AND h.vet_id IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM diet_plans d WHERE d.horse_id = h.id);

INSERT INTO diet_items (diet_plan_id, meal, supply_id, quantity)
SELECT d.id, m.meal, s.id, m.quantity
  FROM diet_plans d
  JOIN horses h ON h.id = d.horse_id
  JOIN (SELECT 'MORNING' AS meal, 'FEED-OAT' AS code, 2.00 AS quantity
        UNION ALL SELECT 'MORNING', 'FEED-HAY', 3.00
        UNION ALL SELECT 'NOON', 'FEED-HAY', 3.00
        UNION ALL SELECT 'NOON', 'FEED-CARROT', 0.50
        UNION ALL SELECT 'EVENING', 'FEED-BRAN', 1.50
        UNION ALL SELECT 'EVENING', 'FEED-HAY', 4.00) m
  JOIN supplies s ON s.code = m.code
 WHERE (h.code LIKE 'DEMO-%' OR h.code LIKE 'RT-%')
   AND d.status = 'ACTIVE' AND d.vet_note = 'Khẩu phần mẫu'
   AND NOT EXISTS (SELECT 1 FROM diet_items i WHERE i.diet_plan_id = d.id);

-- ---------------------------------------------------------------- 2. Tạo các bữa còn thiếu
INSERT INTO care_tasks (horse_id, groom_id, task_type, meal, task_date, due_time, status, created_by)
SELECT h.id, COALESCE(h.groom_id, st.groom_id), 'FEEDING', m.meal, @today - INTERVAL n.n DAY, m.due_time, 'PENDING', @manager
  FROM horses h
  JOIN stalls st ON st.id = h.stall_id
  JOIN (SELECT a.n + b.n * 10 AS n
          FROM (SELECT 0 AS n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4
                UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) a
          JOIN (SELECT 0 AS n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3
                UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6) b) n ON n.n BETWEEN 1 AND 60
  JOIN (SELECT 'MORNING' AS meal, '06:00:00' AS due_time
        UNION ALL SELECT 'NOON', '11:30:00'
        UNION ALL SELECT 'EVENING', '17:30:00') m
 WHERE (h.code LIKE 'DEMO-%' OR h.code LIKE 'RT-%')
   AND h.life_status = 'ACTIVE'
   AND @today - INTERVAL n.n DAY >= COALESCE(h.admitted_at, @today)
   AND EXISTS (SELECT 1 FROM diet_plans d JOIN diet_items i ON i.diet_plan_id = d.id
                WHERE d.horse_id = h.id AND d.status = 'ACTIVE' AND i.meal = m.meal)
   AND NOT EXISTS (SELECT 1 FROM care_tasks t
                    WHERE t.horse_id = h.id AND t.task_type = 'FEEDING' AND t.meal = m.meal
                      AND t.task_date = @today - INTERVAL n.n DAY);

INSERT INTO care_task_items (care_task_id, supply_id, planned_quantity)
SELECT t.id, i.supply_id, i.quantity
  FROM care_tasks t
  JOIN diet_plans d ON d.horse_id = t.horse_id AND d.status = 'ACTIVE'
  JOIN diet_items i ON i.diet_plan_id = d.id AND i.meal = t.meal
 WHERE t.task_type = 'FEEDING' AND t.created_by = @manager AND t.status = 'PENDING'
   AND t.task_date >= @from AND t.task_date < @today
   AND NOT EXISTS (SELECT 1 FROM care_task_items x WHERE x.care_task_id = t.id);

-- ---------------------------------------------------------------- 3. Đánh dấu đã cho ăn
-- Số "bữa thứ mấy" chia 29: dư 0 là bỏ lỡ, dư 8 hoặc 19 là ăn lệch, còn lại ăn đủ. Chạy lại vẫn ra cùng kết quả.
UPDATE care_task_items i
  JOIN care_tasks t ON t.id = i.care_task_id
  JOIN horses h ON h.id = t.horse_id
   SET i.actual_quantity = ROUND(i.planned_quantity * CASE
         MOD(h.id * 7 + DATEDIFF(t.task_date, '2026-01-01') * 3 + FIELD(t.meal, 'MORNING', 'NOON', 'EVENING'), 29)
         WHEN 8 THEN 0.6 WHEN 19 THEN 0.8 ELSE 1 END, 2)
 WHERE (h.code LIKE 'DEMO-%' OR h.code LIKE 'RT-%')
   AND t.task_type = 'FEEDING' AND t.status IN ('PENDING', 'MISSED')
   AND t.task_date >= @from AND t.task_date < @today
   AND MOD(h.id * 7 + DATEDIFF(t.task_date, '2026-01-01') * 3 + FIELD(t.meal, 'MORNING', 'NOON', 'EVENING'), 29) <> 0;

UPDATE care_tasks t
  JOIN horses h ON h.id = t.horse_id
   SET t.variance_reason = CASE
         MOD(h.id * 7 + DATEDIFF(t.task_date, '2026-01-01') * 3 + FIELD(t.meal, 'MORNING', 'NOON', 'EVENING'), 29)
         WHEN 8 THEN 'Ngựa ăn chậm, bỏ dở' WHEN 19 THEN 'Giảm lượng sau buổi tập nặng' END,
       -- Xác nhận sau giờ đến hạn 5 đến 34 phút.
       t.done_at = TIMESTAMP(t.task_date, t.due_time) + INTERVAL 5 + MOD(t.horse_id * 11 + DATEDIFF(t.task_date, '2026-01-01') * 7, 30) MINUTE,
       t.status = 'DONE'
 WHERE (h.code LIKE 'DEMO-%' OR h.code LIKE 'RT-%')
   AND t.task_type = 'FEEDING' AND t.status IN ('PENDING', 'MISSED')
   AND t.due_time IS NOT NULL
   AND t.task_date >= @from AND t.task_date < @today
   AND MOD(h.id * 7 + DATEDIFF(t.task_date, '2026-01-01') * 3 + FIELD(t.meal, 'MORNING', 'NOON', 'EVENING'), 29) <> 0;

UPDATE care_tasks t
  JOIN horses h ON h.id = t.horse_id
   SET t.status = 'MISSED'
 WHERE (h.code LIKE 'DEMO-%' OR h.code LIKE 'RT-%')
   AND t.task_type = 'FEEDING' AND t.status = 'PENDING'
   AND t.task_date >= @from AND t.task_date < @today;

COMMIT;

-- ---------------------------------------------------------------- 4. Kết quả từng ngựa
SELECT h.code, h.name, u.email AS chu_ngua, MIN(t.task_date) AS tu_ngay, MAX(t.task_date) AS den_ngay,
       SUM(t.status = 'DONE') AS da_cho_an,
       SUM(t.status = 'DONE' AND t.variance_reason IS NOT NULL) AS an_lech,
       SUM(t.status = 'MISSED') AS bo_lo
  FROM care_tasks t
  JOIN horses h ON h.id = t.horse_id
  LEFT JOIN users u ON u.id = h.owner_id
 WHERE (h.code LIKE 'DEMO-%' OR h.code LIKE 'RT-%')
   AND t.task_type = 'FEEDING' AND t.task_date >= @from AND t.task_date < @today
 GROUP BY h.id, h.code, h.name, u.email
 ORDER BY h.code;

-- ---------------------------------------------------------------- Hoàn tác (bỏ dấu -- rồi chạy)
-- Xoá các bữa file này tạo. Bữa app đã sinh rồi được chuyển thành đã cho ăn thì không trở lại như cũ.
-- DELETE i FROM care_task_items i JOIN care_tasks t ON t.id = i.care_task_id
--  WHERE t.task_type = 'FEEDING' AND t.created_by IS NOT NULL;
-- DELETE FROM care_tasks WHERE task_type = 'FEEDING' AND created_by IS NOT NULL;
