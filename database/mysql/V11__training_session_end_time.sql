-- Flow 02: giờ kết thúc buổi tập, dùng để chặn trùng lịch của ngựa / Head Trainer.
-- Nullable để giữ dữ liệu cũ; buổi cũ không có end_time thì không tham gia kiểm tra trùng.
-- A database created before this column gets it from Hibernate ddl-auto=update (see CONTRIBUTING 6a).
ALTER TABLE training_sessions ADD COLUMN end_time TIME NULL AFTER start_time;
