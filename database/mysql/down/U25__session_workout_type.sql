-- Trả loại bài tập về tiền tố "CODE | " của volume (volume NULL/rỗng thì chỉ còn CODE), rồi bỏ cột.
-- Lưu ý: volume dài 100 ký tự; nếu mô tả > 100 - (độ dài code + 3) thì UPDATE báo "Data too long" (strict mode) thay vì cắt âm thầm.
UPDATE training_sessions
SET volume = CASE
        WHEN volume IS NULL OR volume = '' THEN workout_type
        ELSE CONCAT(workout_type, ' | ', volume)
    END
WHERE workout_type IS NOT NULL;

ALTER TABLE training_sessions DROP CHECK ck_training_sessions_workout_type;
ALTER TABLE training_sessions DROP COLUMN workout_type;
