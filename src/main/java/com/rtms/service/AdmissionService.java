package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.DossierRequest;
import com.rtms.dto.response.AdmissionResponse;
import com.rtms.entity.HorseAdmission;
import com.rtms.entity.enums.DocumentType;
import com.rtms.exception.ApiException;
import com.rtms.repository.AdmissionDocumentRepository;
import com.rtms.repository.HorseAdmissionRepository;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * Flow 01 – phía chủ ngựa: hồ sơ nhập chuồng (horse_admissions). Người làm: BE2.
 * Trạng thái: DRAFT → SUBMITTED → (RETURNED → SUBMITTED) → SCHEDULED → ADMITTED / REJECTED.
 * Phần quản lý và bác sĩ thú y nằm ở AdmissionReviewService (BE3).
 */
@Service
@RequiredArgsConstructor
public class AdmissionService {

    private final HorseAdmissionRepository admissionRepository;
    private final AdmissionDocumentRepository documentRepository;
    private final UserRepository userRepository;
    private final HorseService horseService;
    private final OwnerProfileService ownerProfileService;
    private final FileStorageService fileStorageService;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;

    /** TODO BE2: horseService.createPending + tạo HorseAdmission DRAFT của chủ ngựa đang đăng nhập. */
    @Transactional
    public AdmissionResponse createDossier(AuthUser me, DossierRequest req) {
        throw ApiException.todo("BE2", "Tạo hồ sơ ngựa");
    }

    /** TODO BE2: chỉ chủ của hồ sơ; chỉ khi DRAFT / RETURNED → "Chỉ sửa được hồ sơ ở trạng thái Nháp hoặc Bị trả lại." */
    @Transactional
    public AdmissionResponse updateDossier(AuthUser me, Long id, DossierRequest req) {
        throw ApiException.todo("BE2", "Sửa hồ sơ ngựa");
    }

    /** TODO BE2: chỉ khi DRAFT / RETURNED, tối đa số file mỗi hồ sơ, lưu qua fileStorageService. */
    @Transactional
    public AdmissionResponse uploadDocument(AuthUser me, Long id, DocumentType type, MultipartFile file) {
        throw ApiException.todo("BE2", "Tải giấy tờ");
    }

    /** TODO BE2 */
    @Transactional
    public AdmissionResponse deleteDocument(AuthUser me, Long id, Long docId) {
        throw ApiException.todo("BE2", "Xoá giấy tờ");
    }

    /**
     * TODO BE2:
     * - ownerProfileService.isComplete → "Vui lòng cập nhật địa chỉ và số CCCD hoặc mã số thuế ..."
     * - ít nhất 1 giấy tờ → "Vui lòng tải lên ít nhất một ảnh giấy tờ của ngựa."
     * - DRAFT / RETURNED → SUBMITTED, báo cho CLUB_MANAGER (notificationService.notifyRole), ghi audit log
     */
    @Transactional
    public AdmissionResponse submit(AuthUser me, Long id) {
        throw ApiException.todo("BE2", "Nộp hồ sơ");
    }

    /** TODO BE2: hồ sơ của tôi, mới nhất trước. */
    @Transactional(readOnly = true)
    public List<AdmissionResponse> myDossiers(AuthUser me) {
        throw ApiException.todo("BE2", "Hồ sơ của tôi");
    }

    /** TODO BE2: chủ ngựa chỉ xem hồ sơ của mình (forbidden); quản lý và bác sĩ thú y xem được tất cả. */
    @Transactional(readOnly = true)
    public AdmissionResponse get(AuthUser me, Long id) {
        throw ApiException.todo("BE2", "Chi tiết hồ sơ");
    }

    public record DocumentFile(Resource resource, String contentType, String fileName) {}

    /** TODO BE2: cùng quyền xem như get(); không có → "Không tìm thấy file giấy tờ." */
    @Transactional(readOnly = true)
    public DocumentFile documentFile(AuthUser me, Long id, Long docId) {
        throw ApiException.todo("BE2", "Xem file giấy tờ");
    }

    /**
     * TODO BE2: dùng chung cho BE3 – lấy hồ sơ hoặc notFound "Không tìm thấy hồ sơ nhập chuồng."
     * AdmissionReviewService gọi hàm này thay vì tự dùng repository.
     */
    @Transactional(readOnly = true)
    public HorseAdmission getEntity(Long id) {
        throw ApiException.todo("BE2", "Lấy hồ sơ theo id");
    }
}
