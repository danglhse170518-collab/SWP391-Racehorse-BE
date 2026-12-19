-- Buổi tập có loại bài tập riêng (workout_type) thay vì nhét tiền tố "CODE | " vào volume.
ALTER TABLE training_sessions
    ADD COLUMN workout_type VARCHAR(20) NULL;

ALTER TABLE training_sessions
    ADD CONSTRAINT ck_training_sessions_workout_type CHECK (workout_type IS NULL OR workout_type IN ('ENDURANCE','SPEED','TRIAL'));

-- Dữ liệu cũ: volume có dạng "CODE | mô tả". Tách code sang workout_type, giữ phần mô tả (rỗng thì NULL).
-- Dòng không có tiền tố hợp lệ (hoặc volume NULL) giữ nguyên. MySQL gán SET từ trái sang phải; cả hai vế đều đọc volume gốc.
UPDATE training_sessions
SET workout_type = UPPER(TRIM(SUBSTRING_INDEX(volume, '|', 1))),
    volume = NULLIF(TRIM(SUBSTRING(volume, LOCATE('|', volume) + 1)), '')
WHERE workout_type IS NULL
  AND volume IS NOT NULL
  AND REGEXP_LIKE(volume, '^[[:space:]]*(ENDURANCE|SPEED|TRIAL)[[:space:]]*[|]', 'i');
