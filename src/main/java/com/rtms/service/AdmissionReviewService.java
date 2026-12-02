package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.AdmissionExamRequest;
import com.rtms.dto.request.PapersCheckRequest;
import com.rtms.dto.response.AdmissionResponse;
import com.rtms.entity.enums.AdmissionStatus;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseAdmissionRepository;
import com.rtms.repository.MedicalRecordRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Collection;

/**
 * Flow 01 – phía câu lạc bộ: quản lý duyệt hồ sơ, hẹn ngày, đối chiếu giấy tờ, nhận ngựa; bác sĩ thú y khám.
 * Người làm: BE3. Lấy hồ sơ qua admissionService.getEntity(id) (BE2).
 * Mỗi thao tác: kiểm tra trạng thái (sai → conflict "Hồ sơ đang ở trạng thái ..."), báo chủ ngựa, ghi audit log.
 */
@Service
@RequiredArgsConstructor
public class AdmissionReviewService {

    private final HorseAdmissionRepository admissionRepository;
    private final MedicalRecordRepository medicalRecordRepository;
    private final AdmissionService admissionService;
    private final StallService stallService;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;

    /** TODO BE3: hàng chờ của quản lý; statuses rỗng thì mặc định SUBMITTED + SCHEDULED. */
    @Transactional(readOnly = true)
    public PageResponse<AdmissionResponse> queue(Collection<AdmissionStatus> statuses, int page, int size) {
        throw ApiException.todo("BE3", "Hàng chờ duyệt hồ sơ");
    }

    /** TODO BE3: SUBMITTED → RETURNED kèm lý do, chủ ngựa sửa rồi nộp lại. */
    @Transactional
    public AdmissionResponse returnDossier(AuthUser me, Long id, String reason) {
        throw ApiException.todo("BE3", "Trả hồ sơ");
    }

    /** TODO BE3: SUBMITTED → SCHEDULED; ngày không ở quá khứ → "Ngày ngựa đến không được ở quá khứ." */
    @Transactional
    public AdmissionResponse scheduleArrival(AuthUser me, Long id, LocalDate arrivalDate) {
        throw ApiException.todo("BE3", "Hẹn ngày ngựa đến");
    }

    /**
     * TODO BE3 (khi SCHEDULED và đã tới ngày hẹn, nếu chưa: "Chưa đến ngày ngựa đến (...)"):
     * - microchip quét được phải trùng hồ sơ → "Số microchip quét được không khớp với hồ sơ (...)"
     * - req.papersMatch() = false → "Giấy tờ gốc không khớp với hồ sơ. Hãy từ chối hồ sơ kèm lý do."
     * - khớp cả hai → admission.papersChecked = true
     */
    @Transactional
    public AdmissionResponse checkPapers(AuthUser me, Long id, PapersCheckRequest req) {
        throw ApiException.todo("BE3", "Đối chiếu giấy tờ và microchip");
    }

    /**
     * TODO BE3 – nhận ngựa:
     * - papersChecked = false → "Cần đối chiếu giấy tờ gốc và quét microchip trước khi nhận ngựa."
     * - examRecord = null → "Bác sĩ thú y chưa ghi kết quả khám nhập chuồng."
     * - stallService.getFreeStall(stallId); ngựa ACTIVE, gán ô chuồng, healthStatus = examRecord.healthStatusAfter
     * - SCHEDULED → ADMITTED (decidedBy, decidedAt), báo chủ ngựa và người chăm ngựa của ô chuồng
     */
    @Transactional
    public AdmissionResponse admit(AuthUser me, Long id, Integer stallId) {
        throw ApiException.todo("BE3", "Nhận ngựa vào chuồng");
    }

    /** TODO BE3: SUBMITTED / SCHEDULED → REJECTED kèm lý do. */
    @Transactional
    public AdmissionResponse reject(AuthUser me, Long id, String reason) {
        throw ApiException.todo("BE3", "Từ chối hồ sơ");
    }

    /** TODO BE3: hồ sơ SCHEDULED chưa có kết quả khám, ngày đến gần nhất trước. */
    @Transactional(readOnly = true)
    public PageResponse<AdmissionResponse> examQueue(int page, int size) {
        throw ApiException.todo("BE3", "Hàng chờ khám nhập chuồng");
    }

    /**
     * TODO BE3: hồ sơ SCHEDULED; bác sĩ thú y ghi MedicalRecord (symptoms, diagnosis, treatmentPlan,
     * healthStatusAfter, examFee), cân nặng lưu vào ngựa, gắn vào admission.examRecord.
     * Mỗi hồ sơ một lần → "Đã ghi kết quả khám nhập chuồng cho ngựa này."
     */
    @Transactional
    public AdmissionResponse recordExam(AuthUser me, Long id, AdmissionExamRequest req) {
        throw ApiException.todo("BE3", "Ghi kết quả khám nhập chuồng");
    }
}
