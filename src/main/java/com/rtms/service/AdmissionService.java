package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.AdmissionExamRequest;
import com.rtms.dto.request.DossierRequest;
import com.rtms.dto.request.PapersCheckRequest;
import com.rtms.dto.response.AdmissionResponse;
import com.rtms.dto.response.HorseDocumentResponse;
import com.rtms.entity.AdmissionDocument;
import com.rtms.entity.Horse;
import com.rtms.entity.HorseAdmission;
import com.rtms.entity.MedicalRecord;
import com.rtms.entity.Stall;
import com.rtms.entity.StallAssignment;
import com.rtms.entity.User;
import com.rtms.entity.enums.AdmissionStatus;
import com.rtms.entity.enums.DocumentType;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.QueueReason;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.StallStatus;
import com.rtms.entity.enums.HorseRegistrationStatus;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseAdmissionRepository;
import com.rtms.repository.HorseDocumentRepository;
import com.rtms.repository.MedicalRecordRepository;
import com.rtms.repository.UserRepository;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.StallAssignmentRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Main-flow 01: hồ sơ nhập chuồng (UC Submit horse dossier, Review dossier and admit horse,
 * Record admission examination; BR-53, BR-54, BR-55).
 */
@Service
@RequiredArgsConstructor
public class AdmissionService {

    private static final DateTimeFormatter VN_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final int MAX_DOCUMENTS = 10;

    private final HorseAdmissionRepository admissionRepository;
    private final HorseDocumentRepository horseDocumentRepository;
    private final MedicalRecordRepository medicalRecordRepository;
    private final UserRepository userRepository;
    private final HorseRepository horseRepository;
    private final StallAssignmentRepository assignmentRepository;
    private final DossierHorseService horseService;
    private final StallService stallService;
    private final OwnerProfileService ownerProfileService;
    private final FileStorageService fileStorage;
    private final CloudinaryService cloudinary;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;
    private final ResponsibleStaffService responsibleStaff;
    private final AdmissionSettings settings;
    private final com.rtms.repository.PreviousRaceRecordRepository previousRaceRepository;

    // ------------------------------------------------------------------ Chủ ngựa

    @Transactional
    public AdmissionResponse createDossier(AuthUser me, DossierRequest req) {
        User owner = user(me);
        Horse horse = horseService.createPending(owner, req);
        HorseAdmission admission = admissionRepository.save(HorseAdmission.builder()
                .horse(horse).status(AdmissionStatus.DRAFT).build());
        auditLogService.log(owner, "HORSE_CREATE", "horses", horse.getId(),
                "Tạo hồ sơ ngựa " + horse.getCode() + " - " + horse.getName());
        return AdmissionResponse.from(admission);
    }

    @Transactional
    public AdmissionResponse updateDossier(AuthUser me, Long id, DossierRequest req) {
        HorseAdmission a = ownedEditable(me, id);
        horseService.updatePending(a.getHorse(), req);
        return AdmissionResponse.from(a);
    }

    @Transactional
    public AdmissionResponse uploadDocument(AuthUser me, Long id, DocumentType type, MultipartFile file) {
        HorseAdmission a = ownedEditable(me, id);
        if (a.getDocuments().size() >= MAX_DOCUMENTS) {
            throw ApiException.badRequest("Mỗi hồ sơ tối đa " + MAX_DOCUMENTS + " file giấy tờ.");
        }
        // Lưu lên Cloudinary: ổ đĩa của Render Free bị xoá mỗi lần deploy hoặc ngủ dậy.
        String contentType = fileStorage.validateDocument(file);
        CloudinaryService.Asset asset = cloudinary.upload(file, false);
        cloudinary.trackReplacement(asset, null);
        a.getDocuments().add(AdmissionDocument.builder()
                .admission(a)
                .docType(type == null ? DocumentType.OTHER : type)
                .fileUrl(asset.url())
                .publicId(asset.publicId())
                .resourceType(asset.resourceType())
                .originalName(FileStorageService.originalName(file))
                .contentType(contentType)
                .uploadedAt(LocalDateTime.now())
                .build());
        admissionRepository.flush();
        return AdmissionResponse.from(a);
    }

    @Transactional
    public AdmissionResponse deleteDocument(AuthUser me, Long id, Long docId) {
        HorseAdmission a = ownedEditable(me, id);
        AdmissionDocument doc = document(a, docId);
        a.getDocuments().remove(doc);
        if (doc.getPublicId() != null) {
            cloudinary.trackReplacement(null,
                    new CloudinaryService.Asset(doc.getFileUrl(), doc.getPublicId(), doc.getResourceType()));
        } else {
            fileStorage.delete(doc.getFileUrl());
        }
        return AdmissionResponse.from(a);
    }

    @Transactional
    public AdmissionResponse submit(AuthUser me, Long id) {
        HorseAdmission a = ownedEditable(me, id);
        if (!ownerProfileService.isComplete(me.id())) {
            throw ApiException.badRequest("Vui lòng cập nhật địa chỉ và số CCCD hoặc mã số thuế "
                    + "trong hồ sơ cá nhân trước khi nộp hồ sơ ngựa.");
        }
        if (a.getHorse().getPhotoUrl() == null || a.getHorse().getPhotoUrl().isBlank()) {
            throw ApiException.badRequest("Vui lòng tải ảnh ngựa trước khi nộp hồ sơ.");
        }
        if (a.getDocuments().isEmpty() && !horseDocumentRepository.existsByHorseId(a.getHorse().getId())) {
            throw ApiException.badRequest("Vui lòng tải lên ít nhất một ảnh giấy tờ của ngựa.");
        }
        a.setStatus(AdmissionStatus.SUBMITTED);
        a.setSubmittedAt(LocalDateTime.now());
        a.getHorse().setRegistrationStatus(HorseRegistrationStatus.SUBMITTED);
        a.getHorse().setRegistrationSubmittedAt(a.getSubmittedAt());
        a.getHorse().setRegistrationReviewReason(null);
        a.getHorse().setRegistrationReviewedAt(null);
        a.getHorse().setRegistrationReviewedBy(null);
        notificationService.notifyRole(RoleCode.CLUB_MANAGER, "Hồ sơ nhập chuồng mới",
                "Chủ ngựa " + a.getHorse().getOwner().getFullName() + " đã nộp hồ sơ ngựa "
                        + a.getHorse().getName() + ".", "/manager/admissions/" + a.getId());
        return AdmissionResponse.from(a);
    }

    @Transactional(readOnly = true)
    public List<AdmissionResponse> myDossiers(AuthUser me) {
        return admissionRepository.findByHorse_Owner_IdOrderByIdDesc(me.id()).stream()
                .map(a -> AdmissionResponse.summary(a, queuePosition(a))).toList();
    }

    // ------------------------------------------------------------------ Xem chung

    @Transactional(readOnly = true)
    public AdmissionResponse get(AuthUser me, Long id) {
        HorseAdmission a = readable(me, id);
        return AdmissionResponse.detail(a, queuePosition(a), null,
                previousRaceRepository.findByHorse_IdOrderByRaceDateDesc(a.getHorse().getId()));
    }

    public record DocumentFile(Resource resource, String contentType, String fileName) {}

    @Transactional(readOnly = true)
    public DocumentFile documentFile(AuthUser me, Long id, Long docId) {
        AdmissionDocument doc = document(readable(me, id), docId);
        Resource resource = doc.getPublicId() != null ? cloudinary.open(doc.getFileUrl()) : legacyFile(doc);
        return new DocumentFile(resource, doc.getContentType(), doc.getOriginalName());
    }

    /** Bản ghi cũ lưu trên ổ đĩa server: file có thể đã mất sau khi Render deploy lại. */
    private Resource legacyFile(AdmissionDocument doc) {
        try {
            return fileStorage.load(doc.getFileUrl());
        } catch (ApiException e) {
            throw ApiException.notFound("File giấy tờ này đã mất trên máy chủ. Vui lòng nhờ chủ ngựa tải lại.");
        }
    }

    @Transactional(readOnly = true)
    public List<HorseDocumentResponse> documentsForHorse(AuthUser me, Long horseId) {
        return admissionRepository.findByHorse_Id(horseId).stream()
                .filter(admission -> canRead(me, admission))
                .flatMap(admission -> admission.getDocuments().stream())
                .map(HorseDocumentResponse::from)
                .toList();
    }

    // ------------------------------------------------------------------ Quản lý câu lạc bộ

    @Transactional(readOnly = true)
    public PageResponse<AdmissionResponse> queue(Collection<AdmissionStatus> statuses, int page, int size) {
        Set<AdmissionStatus> filter = statuses == null || statuses.isEmpty()
                ? EnumSet.of(AdmissionStatus.SUBMITTED, AdmissionStatus.SCHEDULED)
                : EnumSet.copyOf(statuses);
        filter.remove(AdmissionStatus.DRAFT); // Bản nháp chỉ chủ ngựa thấy.
        if (filter.isEmpty()) filter = EnumSet.of(AdmissionStatus.SUBMITTED);
        var pageable = PageRequest.of(page, Math.min(size, 100), Sort.by("submittedAt").ascending());
        return PageResponse.of(admissionRepository.findByStatusIn(filter, pageable), AdmissionResponse::summary);
    }

    @Transactional
    public AdmissionResponse returnDossier(AuthUser me, Long id, String reason) {
        HorseAdmission a = withStatus(id, AdmissionStatus.SUBMITTED);
        a.setStatus(AdmissionStatus.RETURNED);
        a.setReviewedBy(user(me));
        a.setReturnReason(reason.trim());
        a.getHorse().setRegistrationStatus(HorseRegistrationStatus.REJECTED);
        a.getHorse().setRegistrationReviewReason(reason.trim());
        a.getHorse().setRegistrationReviewedAt(LocalDateTime.now());
        a.getHorse().setRegistrationReviewedBy(a.getReviewedBy());
        notifyOwner(a, "Hồ sơ ngựa cần bổ sung",
                "Hồ sơ ngựa " + a.getHorse().getName() + " được trả lại: " + reason.trim());
        return AdmissionResponse.from(a);
    }

    @Transactional
    public AdmissionResponse scheduleArrival(AuthUser me, Long id, LocalDate arrivalDate) {
        return schedule(withStatus(id, AdmissionStatus.SUBMITTED), me, arrivalDate);
    }

    /** Hẹn ngày đến và giữ chỗ ô chuồng (stallId null = ô trống đầu tiên hệ thống gợi ý, BR-54). */
    @Transactional
    public AdmissionResponse scheduleArrival(AuthUser me, Long id, LocalDate arrivalDate, String skipReason,
                                             Integer stallId) {
        AdmissionResponse r = scheduleArrival(me, id, arrivalDate, skipReason);
        HorseAdmission a = find(id);
        Stall stall = stallId != null ? stallService.reserve(stallId) : stallService.reserveFirstAvailable()
                .orElseThrow(() -> ApiException.conflict("Hết ô chuồng trống. Hãy đưa hồ sơ vào hàng chờ."));
        a.setReservedStall(stall);
        notifyOwner(a, "Đã giữ chỗ ô chuồng", "Ô chuồng " + stall.getCode() + " được giữ cho ngựa "
                + a.getHorse().getName() + " tới ngày đến.");
        return AdmissionResponse.from(a);
    }

    /**
     * Hẹn ngày đến cho hồ sơ đã nộp hoặc đang trong hàng chờ. Còn hồ sơ đứng trước trong hàng chờ thì phải
     * nhập lý do bỏ qua, lý do được lưu vào audit log (BR-56).
     */
    @Transactional
    public AdmissionResponse scheduleArrival(AuthUser me, Long id, LocalDate arrivalDate, String skipReason) {
        HorseAdmission a = withStatus(id, AdmissionStatus.SUBMITTED, AdmissionStatus.WAITING_STALL);
        long ahead = a.getStatus() == AdmissionStatus.WAITING_STALL
                ? admissionRepository.countWaitingAhead(a.getId(), a.getQueuedAt())
                : admissionRepository.countByStatus(AdmissionStatus.WAITING_STALL);
        if (ahead > 0) {
            if (skipReason == null || skipReason.isBlank()) {
                throw ApiException.conflict("Còn " + ahead + " hồ sơ đang chờ trước hồ sơ này. "
                        + "Vui lòng nhập lý do bỏ qua hàng chờ.");
            }
            a.setSkipReason(skipReason.trim());
            auditLogService.log(user(me), "ADMISSION_QUEUE_SKIP", "horse_admissions", a.getId(),
                    "Bỏ qua " + ahead + " hồ sơ đang chờ: " + skipReason.trim());
        }
        return schedule(a, me, arrivalDate);
    }

    private AdmissionResponse schedule(HorseAdmission a, AuthUser me, LocalDate arrivalDate) {
        if (arrivalDate.isBefore(LocalDate.now())) {
            throw ApiException.badRequest("Ngày ngựa đến không được ở quá khứ.");
        }
        a.setStatus(AdmissionStatus.SCHEDULED);
        a.setReviewedBy(user(me));
        a.setArrivalDate(arrivalDate);
        a.getHorse().setRegistrationReviewedAt(LocalDateTime.now());
        a.getHorse().setRegistrationReviewedBy(a.getReviewedBy());
        a.setReturnReason(null);
        String date = arrivalDate.format(VN_DATE);
        notifyOwner(a, "Đã hẹn ngày đưa ngựa đến",
                "Vui lòng đưa ngựa " + a.getHorse().getName() + " cùng giấy tờ gốc đến câu lạc bộ ngày " + date + ".");
        notificationService.notifyRole(RoleCode.VETERINARIAN, "Lịch khám nhập chuồng",
                "Ngựa " + a.getHorse().getName() + " sẽ đến ngày " + date + ", cần khám nhập chuồng.",
                "/vet/admission-exams/" + a.getId());
        return AdmissionResponse.from(a);
    }

    @Transactional
    public AdmissionResponse checkPapers(AuthUser me, Long id, PapersCheckRequest req) {
        HorseAdmission a = withStatus(id, AdmissionStatus.SCHEDULED);
        requireArrived(a);
        String chip = a.getHorse().getMicrochipId();
        String scanned = req.scannedMicrochipId();
        if (scanned != null && chip == null) {
            throw ApiException.badRequest("Hồ sơ chưa khai microchip để đối chiếu với mã vừa quét.");
        }
        if (scanned != null && !scanned.equals(chip)) {
            throw ApiException.badRequest("Số microchip quét được không khớp với hồ sơ ("
                    + a.getHorse().getMicrochipId() + "). Kiểm tra lại hoặc từ chối hồ sơ.");
        }
        if (!Boolean.TRUE.equals(req.papersMatch())) {
            throw ApiException.badRequest("Giấy tờ gốc không khớp với hồ sơ. Hãy từ chối hồ sơ kèm lý do.");
        }
        a.setPapersChecked(true);
        auditLogService.log(user(me), "ADMISSION_PAPERS_CHECK", "horse_admissions", a.getId(),
                scanned == null ? "Đã đối chiếu giấy tờ." : "Đã đối chiếu giấy tờ và microchip " + scanned);
        return AdmissionResponse.from(a);
    }

    @Transactional
    public AdmissionResponse admit(AuthUser me, Long id, Integer stallId) {
        return admit(me, id, stallId, null, null);
    }

    /** Nhận ngựa vào ô chuồng và gán HLV, bác sĩ phụ trách (null = người đang phụ trách ít ngựa nhất, BR-57). */
    @Transactional
    public AdmissionResponse admit(AuthUser me, Long id, Integer stallId, Long trainerId, Long vetId) {
        HorseAdmission a = withStatus(id, AdmissionStatus.SCHEDULED);
        requireArrived(a);
        if (!a.isPapersChecked()) {
            throw ApiException.badRequest("Cần đối chiếu giấy tờ gốc trước khi nhận ngựa.");
        }
        if (a.getExamRecord() == null) {
            throw ApiException.badRequest("Bác sĩ thú y chưa ghi kết quả khám nhập chuồng.");
        }
        if (!Boolean.TRUE.equals(a.getExamRecord().getApprovedForAdmission())) {
            throw ApiException.conflict("Cần bác sĩ thú y xác nhận đủ điều kiện nhập chuồng.");
        }
        Stall stall = takeStall(a, stallId);
        User manager = user(me);
        Horse horse = a.getHorse();
        horse.setStall(stall);
        horse.setLifeStatus(LifeStatus.ACTIVE);
        horse.setAdmittedAt(LocalDate.now()); // BR-55: chi phí tính từ ngày này.
        horse.setRegistrationStatus(HorseRegistrationStatus.APPROVED);
        horse.setRegistrationReviewReason(null);
        horse.setRegistrationReviewedBy(manager);
        horse.setRegistrationReviewedAt(LocalDateTime.now());
        stall.setStatus(StallStatus.OCCUPIED);
        assignmentRepository.save(StallAssignment.builder().horse(horse).stall(stall)
                .movedInAt(LocalDateTime.now()).movedBy(manager)
                .reason("Nhận ngựa qua hồ sơ nhập chuồng.").build());

        List<String> warnings = responsibleStaff.assignOnAdmission(horse, trainerId, vetId, manager);
        a.setStatus(AdmissionStatus.ADMITTED);
        a.setReservedStall(stall);
        a.setDecidedBy(manager);
        a.setDecidedAt(LocalDateTime.now());
        a.setDecisionReason(null);

        auditLogService.log(manager, "HORSE_ADMIT", "horses", horse.getId(),
                "Nhận ngựa " + horse.getCode() + " vào ô chuồng " + stall.getCode());
        notifyOwner(a, "Ngựa đã được nhận vào câu lạc bộ",
                "Ngựa " + horse.getName() + " (" + horse.getCode() + ") đã được nhận vào ô chuồng " + stall.getCode() + ".");
        if (stall.getGroom() != null) {
            notificationService.notify(stall.getGroom(), "Ngựa mới trong chuồng của bạn",
                    "Ngựa " + horse.getName() + " được xếp vào ô chuồng " + stall.getCode() + ".",
                    "/groom/horses/" + horse.getId());
        }
        return AdmissionResponse.from(a, null, warnings);
    }

    // ------------------------------------------------------------------ Huỷ, hẹn lại, hàng chờ (BR-53, BR-54, BR-56)

    /**
     * Huỷ hồ sơ trước khi ngựa được nhận. Chủ ngựa huỷ được hồ sơ của mình ở mọi trạng thái trước khi nhận;
     * Club Manager huỷ hồ sơ đã nộp, đang chờ hoặc đã hẹn (ngựa không đến đúng hẹn) và phải nhập lý do.
     */
    @Transactional
    public AdmissionResponse cancel(AuthUser me, Long id, String reason) {
        boolean manager = me.role() == RoleCode.CLUB_MANAGER;
        HorseAdmission a = manager
                ? withStatus(id, AdmissionStatus.SUBMITTED, AdmissionStatus.WAITING_STALL, AdmissionStatus.SCHEDULED)
                : withStatus(id, AdmissionStatus.DRAFT, AdmissionStatus.SUBMITTED, AdmissionStatus.RETURNED,
                        AdmissionStatus.WAITING_STALL, AdmissionStatus.SCHEDULED);
        if (!manager && (a.getHorse().getOwner() == null || !a.getHorse().getOwner().getId().equals(me.id()))) {
            throw ApiException.notFound("Không tìm thấy hồ sơ nhập chuồng.");
        }
        String why = reason == null || reason.isBlank() ? null : reason.trim();
        if (manager && why == null) throw ApiException.badRequest("Vui lòng nhập lý do huỷ hồ sơ.");
        AdmissionStatus before = a.getStatus();
        User actor = user(me);
        closeCancelled(a, manager ? why : (why == null ? "Chủ ngựa huỷ hồ sơ" : "Chủ ngựa huỷ hồ sơ: " + why));
        auditLogService.log(actor, "ADMISSION_CANCEL", "horse_admissions", a.getId(), a.getDecisionReason());
        if (manager) {
            notifyOwner(a, "Hồ sơ ngựa đã bị huỷ", "Hồ sơ ngựa " + a.getHorse().getName() + " đã bị huỷ: " + why);
        } else if (before != AdmissionStatus.DRAFT) {
            notificationService.notifyRole(RoleCode.CLUB_MANAGER, "Chủ ngựa huỷ hồ sơ",
                    "Chủ ngựa " + actor.getFullName() + " đã huỷ hồ sơ ngựa " + a.getHorse().getName() + ".",
                    "/manager/admissions/" + a.getId());
        }
        return AdmissionResponse.from(a);
    }

    /** Ngựa không đến đúng hẹn: Club Manager hẹn ngày khác (BR-54). */
    @Transactional
    public AdmissionResponse reschedule(AuthUser me, Long id, LocalDate arrivalDate) {
        HorseAdmission a = withStatus(id, AdmissionStatus.SCHEDULED);
        if (a.isPapersChecked() || a.getExamRecord() != null) {
            throw ApiException.conflict("Ngựa đã đến và đang được kiểm tra, không hẹn lại được.");
        }
        if (arrivalDate.isBefore(LocalDate.now())) {
            throw ApiException.badRequest("Ngày ngựa đến không được ở quá khứ.");
        }
        LocalDate old = a.getArrivalDate();
        a.setArrivalDate(arrivalDate);
        String date = arrivalDate.format(VN_DATE);
        auditLogService.log(user(me), "ADMISSION_RESCHEDULE", "horse_admissions", a.getId(),
                (old == null ? "" : old.format(VN_DATE)) + " -> " + date);
        notifyOwner(a, "Đã đổi ngày đưa ngựa đến",
                "Vui lòng đưa ngựa " + a.getHorse().getName() + " cùng giấy tờ gốc đến câu lạc bộ ngày " + date + ".");
        notificationService.notifyRole(RoleCode.VETERINARIAN, "Đổi lịch khám nhập chuồng",
                "Ngựa " + a.getHorse().getName() + " đổi ngày đến sang " + date + ".", "/vet/admission-exams/" + a.getId());
        return AdmissionResponse.from(a);
    }

    /** Nhận hồ sơ nhưng chưa có ô chuồng phù hợp hoặc thiếu nhân sự: đưa vào hàng chờ theo thứ tự (BR-56). */
    @Transactional
    public AdmissionResponse waitInQueue(AuthUser me, Long id, QueueReason reason) {
        HorseAdmission a = withStatus(id, AdmissionStatus.SUBMITTED);
        a.setStatus(AdmissionStatus.WAITING_STALL);
        a.setQueuedAt(LocalDateTime.now());
        a.setQueueReason(reason);
        a.setQueueCheckSentAt(null);
        a.setQueueConfirmedAt(null);
        a.setReviewedBy(user(me));
        admissionRepository.flush();
        int position = queuePosition(a);
        auditLogService.log(a.getReviewedBy(), "ADMISSION_QUEUE", "horse_admissions", a.getId(), reason.label());
        notifyOwner(a, "Hồ sơ ngựa đang chờ ô chuồng",
                "Hồ sơ ngựa " + a.getHorse().getName() + " đã được tiếp nhận và đang chờ (" + reason.label()
                        + "), vị trí " + position + " trong hàng chờ.");
        return AdmissionResponse.from(a, position, null);
    }

    /** Chủ ngựa xác nhận vẫn muốn chờ khi được hỏi sau 60 ngày (BR-56). */
    @Transactional
    public AdmissionResponse stayInQueue(AuthUser me, Long id) {
        HorseAdmission a = withStatus(id, AdmissionStatus.WAITING_STALL);
        if (a.getHorse().getOwner() == null || !a.getHorse().getOwner().getId().equals(me.id())) {
            throw ApiException.notFound("Không tìm thấy hồ sơ nhập chuồng.");
        }
        a.setQueueCheckSentAt(null);
        a.setQueueConfirmedAt(LocalDateTime.now());
        return AdmissionResponse.from(a, queuePosition(a), null);
    }

    @Transactional(readOnly = true)
    public List<AdmissionResponse> waitingQueue() {
        List<HorseAdmission> waiting = admissionRepository.findByStatusOrderByQueuedAtAscIdAsc(AdmissionStatus.WAITING_STALL);
        List<AdmissionResponse> out = new java.util.ArrayList<>();
        for (int i = 0; i < waiting.size(); i++) out.add(AdmissionResponse.summary(waiting.get(i), i + 1));
        return out;
    }

    public record QueueCheckResult(int asked, int cancelled, boolean managerAlerted) {}

    /**
     * Job hằng ngày (BR-56): báo Club Manager hồ sơ đầu hàng chờ khi còn ô trống; hỏi chủ ngựa sau
     * queue.confirm_after_days ngày; huỷ hồ sơ nếu không trả lời sau queue.auto_cancel_days ngày.
     */
    @Transactional
    public QueueCheckResult runQueueChecks(LocalDateTime now) {
        List<HorseAdmission> waiting = admissionRepository.findByStatusOrderByQueuedAtAscIdAsc(AdmissionStatus.WAITING_STALL);
        int asked = 0, cancelled = 0;
        for (HorseAdmission a : waiting) {
            if (a.getQueueCheckSentAt() != null) {
                if (!a.getQueueCheckSentAt().plusDays(settings.queueAutoCancelDays()).isAfter(now)) {
                    closeCancelled(a, "Chủ ngựa không xác nhận tiếp tục chờ sau " + settings.queueAutoCancelDays() + " ngày.");
                    notifyOwner(a, "Hồ sơ ngựa đã bị huỷ",
                            "Hồ sơ ngựa " + a.getHorse().getName() + " đã bị huỷ vì bạn không xác nhận tiếp tục chờ ô chuồng.");
                    cancelled++;
                }
                continue;
            }
            LocalDateTime since = a.getQueueConfirmedAt() != null && a.getQueueConfirmedAt().isAfter(a.getQueuedAt())
                    ? a.getQueueConfirmedAt() : a.getQueuedAt();
            if (since != null && !since.plusDays(settings.queueConfirmAfterDays()).isAfter(now)) {
                a.setQueueCheckSentAt(now);
                notifyOwner(a, "Bạn có muốn tiếp tục chờ ô chuồng?",
                        "Hồ sơ ngựa " + a.getHorse().getName() + " đã chờ " + settings.queueConfirmAfterDays()
                                + " ngày. Vui lòng xác nhận tiếp tục chờ trong " + settings.queueAutoCancelDays()
                                + " ngày, nếu không hồ sơ sẽ bị huỷ.");
                asked++;
            }
        }
        HorseAdmission first = waiting.stream().filter(a -> a.getStatus() == AdmissionStatus.WAITING_STALL)
                .findFirst().orElse(null);
        boolean alerted = false;
        if (first != null && !stallService.available().isEmpty()) {
            notificationService.notifyRole(RoleCode.CLUB_MANAGER, "Có ô chuồng trống cho hàng chờ",
                    "Hồ sơ đầu hàng chờ: ngựa " + first.getHorse().getName() + ", chờ từ "
                            + first.getQueuedAt().toLocalDate().format(VN_DATE) + ".",
                    "/manager/admissions/" + first.getId());
            alerted = true;
        }
        return new QueueCheckResult(asked, cancelled, alerted);
    }

    /** Ô chuồng khi nhận ngựa: ô đã giữ, hoặc ô Club Manager chọn khác (trả ô đã giữ). */
    private Stall takeStall(HorseAdmission a, Integer stallId) {
        Stall reserved = a.getReservedStall();
        if (reserved != null && (stallId == null || stallId.equals(reserved.getId()))) {
            return stallService.takeReserved(reserved.getId());
        }
        if (stallId == null) throw ApiException.badRequest("Vui lòng chọn ô chuồng.");
        releaseStall(a);
        return stallService.getFreeStall(stallId);
    }

    /** Trả ô chuồng đang giữ cho hồ sơ (từ chối, huỷ, đổi ô). */
    private void releaseStall(HorseAdmission a) {
        Stall reserved = a.getReservedStall();
        if (reserved == null) return;
        if (reserved.getStatus() == StallStatus.RESERVED) reserved.setStatus(StallStatus.AVAILABLE);
        a.setReservedStall(null);
    }

    private Integer queuePosition(HorseAdmission a) {
        if (a.getStatus() != AdmissionStatus.WAITING_STALL || a.getQueuedAt() == null) return null;
        return (int) admissionRepository.countWaitingAhead(a.getId(), a.getQueuedAt()) + 1;
    }

    /** Đóng hồ sơ ở trạng thái Đã huỷ, trả ô chuồng đang giữ; ngựa thành Không được nhận. */
    private void closeCancelled(HorseAdmission a, String reason) {
        a.setStatus(AdmissionStatus.CANCELLED);
        a.setCancelledAt(LocalDateTime.now());
        a.setDecisionReason(reason);
        releaseStall(a);
        Horse h = a.getHorse();
        h.setLifeStatus(LifeStatus.NOT_ADMITTED);
        h.setRegistrationStatus(HorseRegistrationStatus.REJECTED);
        h.setRegistrationReviewReason("Hồ sơ đã huỷ: " + reason);
    }

    @Transactional
    public AdmissionResponse reject(AuthUser me, Long id, String reason) {
        HorseAdmission a = withStatus(id, AdmissionStatus.SUBMITTED, AdmissionStatus.SCHEDULED);
        User manager = user(me);
        a.setStatus(AdmissionStatus.REJECTED);
        a.setDecidedBy(manager);
        a.setDecidedAt(LocalDateTime.now());
        a.setDecisionReason(reason.trim());
        a.getHorse().setRegistrationStatus(HorseRegistrationStatus.REJECTED);
        a.getHorse().setRegistrationReviewReason(reason.trim());
        a.getHorse().setRegistrationReviewedBy(manager);
        a.getHorse().setRegistrationReviewedAt(a.getDecidedAt());
        a.getHorse().setLifeStatus(LifeStatus.NOT_ADMITTED);
        releaseStall(a);
        auditLogService.log(manager, "ADMISSION_REJECT", "horse_admissions", a.getId(), reason.trim());
        notifyOwner(a, "Hồ sơ ngựa bị từ chối",
                "Hồ sơ ngựa " + a.getHorse().getName() + " bị từ chối: " + reason.trim());
        return AdmissionResponse.from(a);
    }

    // ------------------------------------------------------------------ Bác sĩ thú y

    @Transactional(readOnly = true)
    public PageResponse<AdmissionResponse> examQueue(int page, int size) {
        var pageable = PageRequest.of(page, Math.min(size, 100), Sort.by("arrivalDate").ascending());
        return PageResponse.of(admissionRepository.waitingForVet(AdmissionStatus.SCHEDULED, pageable),
                AdmissionResponse::summary);
    }

    @Transactional
    public AdmissionResponse recordExam(AuthUser me, Long id, AdmissionExamRequest req) {
        HorseAdmission a = withStatus(id, AdmissionStatus.SCHEDULED);
        requireArrived(a);
        if (a.getExamRecord() != null) {
            throw ApiException.conflict("Đã ghi kết quả khám nhập chuồng cho ngựa này.");
        }
        User vet = user(me);
        Horse horse = a.getHorse();
        MedicalRecord record = medicalRecordRepository.save(MedicalRecord.builder()
                .horse(horse)
                .vet(vet)
                .examDate(LocalDateTime.now())
                .symptoms(req.symptoms())
                .diagnosis(req.diagnosis().trim())
                .healthStatusAfter(req.healthStatus())
                .fitForTraining(req.fitForTraining())
                .approvedForAdmission(req.approvedForAdmission())
                .examFee(req.examFee())
                .weightKg(req.weightKg())
                .build());
        a.setExamRecord(record);
        horse.setHealthStatus(req.healthStatus()); // BR-09: tình trạng đầu tiên do lần khám nhập chuồng đặt.
        if (req.weightKg() != null) horse.setWeightKg(req.weightKg());

        auditLogService.log(vet, "ADMISSION_EXAM", "medical_records", record.getId(),
                "Khám nhập chuồng ngựa " + horse.getCode() + ": " + req.healthStatus());
        notificationService.notifyRole(RoleCode.CLUB_MANAGER, "Đã có kết quả khám nhập chuồng",
                "Ngựa " + horse.getName() + " đã được khám nhập chuồng.", "/manager/admissions/" + a.getId());
        if (Boolean.FALSE.equals(req.approvedForAdmission())) rejectNotFit(a, vet);
        return AdmissionResponse.from(a);
    }

    @Transactional
    public AdmissionResponse decideExam(AuthUser me, Long id, boolean approved) {
        HorseAdmission a = withStatus(id, AdmissionStatus.SCHEDULED);
        MedicalRecord exam = a.getExamRecord();
        if (exam == null || exam.getApprovedForAdmission() != null) {
            throw ApiException.conflict("Chỉ xác nhận được lần khám đã có kết quả và đang chờ kết luận.");
        }
        exam.setApprovedForAdmission(approved);
        auditLogService.log(user(me), "ADMISSION_EXAM_DECISION", "medical_records", exam.getId(),
                approved ? "Đủ điều kiện nhập chuồng." : "Chưa đủ điều kiện nhập chuồng.");
        notificationService.notifyRole(RoleCode.CLUB_MANAGER, "Đã có kết luận của thú y",
                "Đã cập nhật kết luận cho ngựa " + a.getHorse().getName(), "/manager/admissions/" + id);
        if (!approved) rejectNotFit(a, user(me));
        return AdmissionResponse.from(a);
    }

    /** BR-54: bác sĩ kết luận không đủ điều kiện thì hồ sơ bị từ chối, trả ô chuồng, ngựa Không được nhận. */
    private void rejectNotFit(HorseAdmission a, User vet) {
        String reason = "Bác sĩ thú y kết luận ngựa không đủ điều kiện nhập chuồng"
                + (a.getExamRecord() != null && a.getExamRecord().getDiagnosis() != null
                ? ": " + a.getExamRecord().getDiagnosis() : ".");
        a.setStatus(AdmissionStatus.REJECTED);
        a.setDecidedBy(vet);
        a.setDecidedAt(LocalDateTime.now());
        a.setDecisionReason(reason);
        releaseStall(a);
        Horse h = a.getHorse();
        h.setLifeStatus(LifeStatus.NOT_ADMITTED);
        h.setRegistrationStatus(HorseRegistrationStatus.REJECTED);
        h.setRegistrationReviewReason(reason);
        h.setRegistrationReviewedAt(a.getDecidedAt());
        auditLogService.log(vet, "ADMISSION_REJECT_NOT_FIT", "horse_admissions", a.getId(), reason);
        notifyOwner(a, "Hồ sơ ngựa bị từ chối", "Hồ sơ ngựa " + h.getName() + " bị từ chối: " + reason);
    }

    // ------------------------------------------------------------------ Hỗ trợ

    private User user(AuthUser me) {
        return userRepository.findById(me.id()).orElseThrow();
    }

    private HorseAdmission find(Long id) {
        return admissionRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy hồ sơ nhập chuồng."));
    }

    /** Chủ ngựa chỉ xem hồ sơ của mình; quản lý và bác sĩ thú y xem mọi hồ sơ đã nộp. */
    private HorseAdmission readable(AuthUser me, Long id) {
        HorseAdmission a = find(id);
        if (!canRead(me, a)) {
            throw ApiException.notFound("Không tìm thấy hồ sơ nhập chuồng.");
        }
        return a;
    }

    private boolean canRead(AuthUser me, HorseAdmission a) {
        if (a.getHorse().isDeleted()) return false;
        boolean owner = a.getHorse().getOwner() != null && a.getHorse().getOwner().getId().equals(me.id());
        boolean staff = (me.role() == RoleCode.CLUB_MANAGER || me.role() == RoleCode.VETERINARIAN)
                && a.getStatus() != AdmissionStatus.DRAFT;
        return owner || staff;
    }

    private HorseAdmission ownedEditable(AuthUser me, Long id) {
        HorseAdmission a = editableLocked(id);
        if (a.getHorse().getOwner() == null || !a.getHorse().getOwner().getId().equals(me.id())) {
            throw ApiException.notFound("Không tìm thấy hồ sơ nhập chuồng.");
        }
        if (!a.isEditableByOwner()) {
            throw ApiException.conflict("Chỉ sửa được hồ sơ ở trạng thái Nháp hoặc Bị trả lại.");
        }
        return a;
    }

    private HorseAdmission withStatus(Long id, AdmissionStatus... allowed) {
        HorseAdmission a = editableLocked(id);
        if (!List.of(allowed).contains(a.getStatus())) {
            throw ApiException.conflict("Hồ sơ đang ở trạng thái " + AdmissionResponse.statusLabel(a.getStatus())
                    + ", không thực hiện được thao tác này.");
        }
        return a;
    }

    /** Serialize legacy edits/reviews with the newer horse approval flow. */
    private HorseAdmission editableLocked(Long id) {
        Long horseId = admissionRepository.findHorseId(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy hồ sơ nhập chuồng."));
        Horse horse = horseRepository.findForUpdate(horseId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        HorseAdmission admission = admissionRepository.findForUpdate(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy hồ sơ nhập chuồng."));
        if (horse.getLifeStatus() == LifeStatus.ACTIVE || horse.getStall() != null) {
            throw ApiException.conflict("Ngựa đã được nhập chuồng. Hồ sơ cũ không còn được chỉnh sửa hoặc tiếp nhận lại.");
        }
        admission.setHorse(horse);
        return admission;
    }

    private void requireArrived(HorseAdmission a) {
        if (a.getArrivalDate() != null && LocalDate.now().isBefore(a.getArrivalDate())) {
            throw ApiException.badRequest("Chưa đến ngày ngựa đến (" + a.getArrivalDate().format(VN_DATE) + ").");
        }
    }

    private AdmissionDocument document(HorseAdmission a, Long docId) {
        return a.getDocuments().stream().filter(d -> d.getId().equals(docId)).findFirst()
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy file giấy tờ."));
    }

    private void notifyOwner(HorseAdmission a, String title, String content) {
        notificationService.notify(a.getHorse().getOwner(), title, content, "/owner/dossiers/" + a.getId());
    }
}
