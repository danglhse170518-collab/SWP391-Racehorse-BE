-- Luồng 1 lưu kết quả khám ở exam_record_id. Hồ sơ chờ quyết định vẫn là SCHEDULED.
-- Không suy ra kết luận của bác sĩ từ trạng thái EXAMINED của cơ sở dữ liệu cũ.
UPDATE horse_admissions
SET status = 'SCHEDULED'
WHERE status = 'EXAMINED'
  AND decided_at IS NULL
  AND cancelled_at IS NULL
  AND papers_checked = TRUE
  AND arrival_date IS NOT NULL
  AND EXISTS (
      SELECT 1
      FROM horses h JOIN medical_records m ON m.horse_id = h.id
      WHERE h.id = horse_admissions.horse_id
        AND m.id = horse_admissions.exam_record_id
        AND m.exam_type = 'ADMISSION'
        AND h.registration_status = 'SUBMITTED'
        AND h.life_status = 'PENDING_ADMISSION'
        AND h.admitted_at IS NULL AND h.stall_id IS NULL
        AND h.deleted = FALSE
  );
