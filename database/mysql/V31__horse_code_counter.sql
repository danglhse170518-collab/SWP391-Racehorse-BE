CREATE TABLE IF NOT EXISTS horse_code_counter (
    id INT PRIMARY KEY,
    last_number BIGINT NOT NULL
);
INSERT INTO horse_code_counter (id, last_number)
SELECT 1, GREATEST(COUNT(*), COALESCE(MAX(CASE
    WHEN code REGEXP '^HR-[0-9]+$' THEN CAST(SUBSTRING(code, 4) AS UNSIGNED)
END), 0)) FROM horses
ON DUPLICATE KEY UPDATE last_number = horse_code_counter.last_number;
