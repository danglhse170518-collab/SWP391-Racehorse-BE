SET @lock_changes = (
    SELECT GROUP_CONCAT(CONCAT('MODIFY COLUMN `', COLUMN_NAME, '` ', COLUMN_TYPE, ' NULL')
                        ORDER BY ORDINAL_POSITION SEPARATOR ', ')
    FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'training_locks'
      AND column_name IN ('locked_at', 'locked_by', 'source')
      AND is_nullable = 'NO' AND column_default IS NULL AND extra = ''
      AND (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = DATABASE() AND table_name = 'training_locks'
             AND column_name IN ('placed_at','placed_by','record_id') AND is_nullable = 'NO') = 3
);
SET @lock_sql = IF(@lock_changes IS NULL, 'SELECT 1', CONCAT('ALTER TABLE training_locks ', @lock_changes));
PREPARE rtms_lock_compat FROM @lock_sql;
EXECUTE rtms_lock_compat;
DEALLOCATE PREPARE rtms_lock_compat;
