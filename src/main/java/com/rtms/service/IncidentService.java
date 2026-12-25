package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.HorseConditionReportRequest;
import com.rtms.dto.response.IncidentResponse;
import com.rtms.dto.response.NotificationResponse;
import com.rtms.entity.CareTask;
import com.rtms.entity.Horse;
import com.rtms.entity.Incident;
import com.rtms.entity.IncidentPhoto;
import com.rtms.entity.User;
import com.rtms.entity.enums.ExamType;
import com.rtms.entity.enums.IncidentStatus;
import com.rtms.entity.enums.IncidentType;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.IncidentRepository;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.MedicalRecordRepository;
import com.rtms.repository.NotificationRepository;
import com.rtms.repository.UserRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * Báo cáo nhanh, dấu hiệu bất thường khi chăm sóc và sự cố kèm ảnh (BR-24) dùng chung hồ sơ.
 * Bác sĩ tiếp nhận và lập bệnh án theo Flow 03. Đau bụng và sốt được đánh dấu khẩn.
 */
@Service
@RequiredArgsConstructor
public class IncidentService {

    static final int MAX_PHOTOS = 5;
    static final long MAX_PHOTO_BYTES = 5L * 1024 * 1024;
    private static final Set<String> PHOTO_TYPES = Set.of("image/jpeg", "image/png");
    private static final String LINK_VET = "/vet/incidents/";
    private static final String LINK_GROOM = "/groom/incidents/";

    private final VetDutyService duty;
    private final IncidentRepository incidentRepository;
    private final MedicalRecordRepository medicalRecords;
    private final HorseService horseService;
    private final HorseRepository horses;
    private final UserRepository userRepository;
    private final CloudinaryService cloudinary;
    private final NotificationService notificationService;
    private final NotificationRepository notifications;
    private final AuditLogService auditLogService;

    public record ReportableHorse(Long id, String name, String code, String stallCode) {}

    @Transactional(readOnly = true)
    public List<ReportableHorse> reportableHorses(Long groomId) {
        // Ngựa Groom đang chăm hôm nay: ngựa chính không có người trực thay và ngựa đang trực thay.
        return GroomAssignmentService.horsesCaredToday(groomId).stream()
                .map(h -> new ReportableHorse(h.getId(), h.getName(), h.getCode(), h.getStall().getCode())).toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> unread(AuthUser me, int page, int size) {
        String prefix = me.role() == RoleCode.GROOM ? LINK_GROOM : LINK_VET;
        return PageResponse.of(notifications.findByUser_IdAndReadFalseAndLinkStartingWithOrderByIdDesc(
                me.id(), prefix, PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 100)))),
                NotificationResponse::from);
    }

    @Transactional
    public IncidentResponse reportCondition(AuthUser me, HorseConditionReportRequest request) {
        if (request.description() == null || request.description().isBlank()) {
            throw ApiException.badRequest("Vui lòng mô tả tình trạng ngựa.");
        }
        return submit(me, request.horseId(), request.incidentType() == null ? IncidentType.OTHER : request.incidentType(),
                request.description(), List.of());
    }

    @Transactional
    public IncidentResponse report(AuthUser me, Long horseId, IncidentType type, String description,
                                   List<MultipartFile> photos) {
        List<MultipartFile> files = photos == null ? List.of() : photos.stream().filter(f -> f != null && !f.isEmpty()).toList();
        if (files.isEmpty()) throw ApiException.badRequest("Vui lòng đính kèm ít nhất 1 ảnh.");
        return submit(me, horseId, type, description, files);
    }

    private IncidentResponse submit(AuthUser me, Long horseId, IncidentType type, String description,
                                    List<MultipartFile> files) {
        if (me.role() != RoleCode.GROOM) throw ApiException.forbidden("Chỉ người chăm ngựa báo sự cố.");
        if (horseId == null || type == null) throw ApiException.badRequest("Vui lòng chọn ngựa và loại sự cố.");
        Horse horse = horseService.getById(horseId);
        CareAccess.checkCanViewHorse(horse, me);
        String text = description == null || description.isBlank() ? null : description.trim();
        if (text != null && text.length() > 1000) throw ApiException.badRequest("Mô tả tối đa 1000 ký tự.");
        if (type == IncidentType.OTHER && text == null) throw ApiException.badRequest("Vui lòng mô tả sự cố.");
        if (files.size() > MAX_PHOTOS) throw ApiException.badRequest("Tối đa " + MAX_PHOTOS + " ảnh cho một sự cố.");
        for (MultipartFile f : files) {
            if (!PHOTO_TYPES.contains(f.getContentType())) throw ApiException.badRequest("Ảnh chỉ nhận JPG hoặc PNG.");
            if (f.getSize() > MAX_PHOTO_BYTES) throw ApiException.badRequest("Mỗi ảnh tối đa 5 MB.");
        }

        String title = (type.urgent() ? "Sự cố KHẨN: " : files.isEmpty() ? "Báo tình trạng: " : "Sự cố mới: ")
                + type.label() + " - " + horse.getName();
        return createAndNotify(horse, userRepository.getReferenceById(me.id()), type, text, files, title);
    }

    // Việc có thể được giao lại cho Groom khác. confirm đã khóa việc và kiểm tra người được giao.
    @Transactional
    void reportAbnormalTask(CareTask task) {
        String text = "Phát hiện bất thường khi " + task.getTaskType().getDisplayName().toLowerCase()
                + (CareAccess.isBlank(task.getGroomNote()) ? "." : ": " + task.getGroomNote());
        createAndNotify(task.getHorse(), task.getGroom(), IncidentType.OTHER, text, List.of(),
                "Ngựa " + task.getHorse().getName() + " có dấu hiệu bất thường");
    }

    // Phiếu ngày đã khóa ngựa, xác minh Groom đang chăm và gom mọi bất thường vào một sự cố.
    Long reportDailyCheck(Horse horse, User groom, IncidentType requested, String abnormal) {
        var type = requested == null ? IncidentType.OTHER : requested;
        String title = (type.urgent() ? "Sự cố KHẨN: " : "Báo tình trạng: ") + type.label() + " - " + horse.getName();
        return createAndNotify(horse, groom, type, preview("Kiểm tra hằng ngày: " + abnormal), List.of(), title).id();
    }

    private IncidentResponse createAndNotify(Horse horse, User groom, IncidentType type, String text,
                                             List<MultipartFile> files, String title) {
        if (horse.getLifeStatus() != LifeStatus.ACTIVE || horse.isDeleted()) {
            throw ApiException.badRequest("Chỉ báo sự cố cho ngựa đang ở trung tâm.");
        }
        if (horse.getStall() == null || !horse.getStall().isActive()) {
            throw ApiException.conflict("Ô chuồng của ngựa không còn hoạt động.");
        }
        LocalDateTime reportedAt = duty.now();
        User assigned = duty.onCall(reportedAt, horse.getVet());
        Incident incident = Incident.builder().horse(horse).reportedBy(groom).incidentType(type).description(text)
                .urgent(type.urgent()).reportedAt(reportedAt).dutyVet(assigned).build();
        for (MultipartFile f : files) {
            CloudinaryService.Asset asset = cloudinary.upload(f, true);
            cloudinary.trackReplacement(asset, null); // xoá ảnh nếu transaction lỗi
            incident.getPhotos().add(IncidentPhoto.builder().incident(incident).photoUrl(asset.url())
                    .publicId(asset.publicId()).build());
        }
        incident = incidentRepository.save(incident);

        String content = preview(groom.getFullName() + " báo về ngựa " + horse.getName() + " (ô "
                + horse.getStall().getCode() + ")" + (text == null ? "." : ": " + text));
        if (assigned == null) {
            notificationService.notifyRole(RoleCode.CLUB_MANAGER, "Chưa có bác sĩ trực " + horse.getName(),
                    content, "/manager/incidents/" + incident.getId());
        } else {
            notificationService.notify(assigned, title, content, LINK_VET + incident.getId());
        }
        auditLogService.log(groom, "INCIDENT_REPORT", "incidents", incident.getId(),
                type.label() + (incident.isUrgent() ? " (khẩn)" : "") + " - ngựa " + horse.getCode());
        return IncidentResponse.from(incident);
    }

    // Bản gốc vẫn lưu đủ 1000 ký tự. Chừa chỗ cho tên ngựa, Groom và ô chuồng trong thông báo.
    private static String preview(String text) {
        if (text.length() <= 1000) return text;
        int end = Character.isHighSurrogate(text.charAt(998)) ? 998 : 999;
        return text.substring(0, end) + "…";
    }

    /** Hộp thư sự cố: bác sĩ, Club Manager, HLV xem hết; Groom xem sự cố của ngựa mình chăm hoặc mình báo. */
    @Transactional(readOnly = true)
    public PageResponse<IncidentResponse> list(AuthUser me, IncidentStatus status, Long horseId, Boolean urgent,
                                               int page, int size) {
        Long groomId = me.role() == RoleCode.GROOM ? me.id() : null;
        // Groom: ngựa đang chăm hôm nay (ngựa chính không có người trực thay, ngựa đang trực thay); -1 tránh "in ()".
        List<Long> cared = new java.util.ArrayList<>(List.of(-1L));
        if (groomId != null) GroomAssignmentService.horsesCaredToday(groomId).forEach(h -> cared.add(h.getId()));
        return PageResponse.of(incidentRepository.search(status, horseId, urgent, groomId, cared,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100))),
                i -> groomId == null ? IncidentResponse.from(i) : IncidentResponse.forGroom(i, null));
    }

    @Transactional(readOnly = true)
    public IncidentResponse get(AuthUser me, Long id) {
        Incident incident = readable(me, id);
        boolean canAcknowledge = me.role() == RoleCode.VETERINARIAN && incident.getStatus() == IncidentStatus.OPEN
                && duty.canRespond(incident, me.id());
        if (me.role() == RoleCode.GROOM && incident.getStatus() == IncidentStatus.CLOSED) {
            var exam = medicalRecords.findFirstByIncidentIdAndHorse_IdAndExamTypeOrderByIdDesc(
                            id, incident.getHorse().getId(), ExamType.INCIDENT)
                    .map(record -> new IncidentResponse.GroomExam(record.getDiagnosis(), record.getInjuryLocations(),
                            record.getCareWarning() != null ? record.getCareWarning() : legacyCareWarning(incident)))
                    .orElse(null);
            return IncidentResponse.forGroom(incident, exam);
        }
        return IncidentResponse.from(incident, canAcknowledge);
    }

    // Trước V31, lời dặn được ghép vào cuối ghi chú đóng sự cố.
    private static String legacyCareWarning(Incident incident) {
        String note = incident.getHandlingNote();
        String marker = " Lưu ý của bác sĩ: ";
        if (note == null || !note.startsWith("Đã khám và lập bệnh án số ")) return null;
        int start = note.indexOf(marker);
        return start < 0 ? null : note.substring(start + marker.length()).strip();
    }

    @Transactional(readOnly = true)
    public PageResponse<IncidentResponse> trainerAlerts(AuthUser me, IncidentStatus status, int page, int size) {
        if (me.role() != RoleCode.HEAD_TRAINER) throw ApiException.forbidden("Chỉ dành cho HLV phụ trách.");
        return PageResponse.of(incidentRepository.trainerAlerts(me.id(), status,
                PageRequest.of(Math.max(0, page), Math.min(50, Math.max(1, size)))), IncidentResponse::from);
    }

    private void notifyTrainer(Incident incident) {
        var horse = incident.getHorse();
        if (horse.getTrainer() == null || incident.getReportedBy().getRole().getCode() != RoleCode.GROOM) return;
        notificationService.notify(horse.getTrainer(), "Bác sĩ đã xác nhận báo cáo của Groom",
                horse.getName() + " (" + horse.getCode() + ") · " + incident.getIncidentType().label()
                        + " · " + incident.getStatus().label(), "/training/incidents/" + incident.getId());
    }

    /** Bác sĩ nhận xử lý: báo Groom và HLV phụ trách. */
    @Transactional
    public IncidentResponse acknowledge(AuthUser me, Long id) {
        Incident i = lockIncident(id);
        if (i.getStatus() == IncidentStatus.OPEN) duty.requireResponder(i, me.id());
        if (i.getStatus() != IncidentStatus.OPEN) throw ApiException.conflict("Sự cố này đã có bác sĩ nhận xử lý.");
        User vet = userRepository.getReferenceById(me.id());
        notifications.findByUser_IdAndLinkAndReadFalse(me.id(), LINK_VET + id).forEach(n -> n.setRead(true));
        i.setStatus(IncidentStatus.IN_PROGRESS);
        i.setHandledBy(vet);
        i.setHandledAt(LocalDateTime.now());
        notifyTrainer(i);
        notificationService.notify(i.getReportedBy(), "Bác sĩ đã nhận xử lý sự cố",
                i.getIncidentType().label() + " - ngựa " + i.getHorse().getName() + ".", LINK_GROOM + i.getId());
        return IncidentResponse.from(i);
    }

    /** Bác sĩ đóng sự cố kèm ghi chú xử lý. */
    @Transactional
    public IncidentResponse close(AuthUser me, Long id, String note) {
        Incident i = lockIncident(id);
        if (i.getStatus() == IncidentStatus.OPEN) duty.requireResponder(i, me.id());
        if (i.getStatus() == IncidentStatus.IN_PROGRESS && !i.getHandledBy().getId().equals(me.id())) {
            throw ApiException.forbidden("Chỉ bác sĩ đã tiếp nhận mới được đóng sự cố.");
        }
        if (i.getStatus() == IncidentStatus.CLOSED) throw ApiException.conflict("Sự cố này đã đóng.");
        User vet = userRepository.findById(me.id()).orElseThrow();
        boolean firstConfirmation = i.getStatus() == IncidentStatus.OPEN;
        i.setStatus(IncidentStatus.CLOSED);
        i.setHandledBy(vet);
        i.setHandledAt(LocalDateTime.now());
        i.setHandlingNote(note.trim());
        if (firstConfirmation) notifyTrainer(i);
        auditLogService.log(vet, "INCIDENT_CLOSE", "incidents", i.getId(), note.trim());
        notificationService.notify(i.getReportedBy(), "Sự cố đã được xử lý",
                preview(i.getIncidentType().label() + " - ngựa " + i.getHorse().getName() + ": " + note.trim()),
                LINK_GROOM + i.getId());
        return IncidentResponse.from(i);
    }

    Incident lockIncident(Long id) {
        return incidentRepository.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy sự cố."));
    }

    private Incident load(Long id) {
        return incidentRepository.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy sự cố."));
    }

    private Incident readable(AuthUser me, Long id) {
        Incident i = load(id);
        if (me.role() == RoleCode.GROOM) {
            boolean mine = i.getReportedBy().getId().equals(me.id());
            boolean myHorse = GroomAssignmentService.caresForToday(i.getHorse(), me.id());
            if (!mine && !myHorse) throw ApiException.notFound("Không tìm thấy sự cố.");
        }
        return i;
    }
}
