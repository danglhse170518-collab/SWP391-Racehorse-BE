package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.IncidentResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.Incident;
import com.rtms.entity.IncidentPhoto;
import com.rtms.entity.User;
import com.rtms.entity.enums.IncidentStatus;
import com.rtms.entity.enums.IncidentType;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.IncidentRepository;
import com.rtms.repository.HorseRepository;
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
 * Groom báo sự cố của ngựa (BR-24): loại, mô tả, 1-5 ảnh JPG/PNG tối đa 5 MB; báo bác sĩ thú y ngay,
 * đau bụng và sốt là khẩn. Bác sĩ nhận xử lý rồi đóng sự cố kèm ghi chú (khám bệnh chi tiết thuộc Flow 03).
 */
@Service
@RequiredArgsConstructor
public class IncidentService {

    static final int MAX_PHOTOS = 5;
    static final long MAX_PHOTO_BYTES = 5L * 1024 * 1024;
    private static final Set<String> PHOTO_TYPES = Set.of("image/jpeg", "image/png");
    private static final String LINK_VET = "/vet/incidents/";
    private static final String LINK_GROOM = "/groom/incidents/";

    private final IncidentRepository incidentRepository;
    private final HorseService horseService;
    private final HorseRepository horses;
    private final UserRepository userRepository;
    private final CloudinaryService cloudinary;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;

    public record ReportableHorse(Long id, String name, String code, String stallCode) {}

    @Transactional(readOnly = true)
    public List<ReportableHorse> reportableHorses(Long groomId) {
        return horses.findActiveForGroom(groomId).stream()
                .map(h -> new ReportableHorse(h.getId(), h.getName(), h.getCode(), h.getStall().getCode())).toList();
    }

    @Transactional
    public IncidentResponse report(AuthUser me, Long horseId, IncidentType type, String description,
                                   List<MultipartFile> photos) {
        if (me.role() != RoleCode.GROOM) throw ApiException.forbidden("Chỉ người chăm ngựa báo sự cố.");
        if (horseId == null || type == null) throw ApiException.badRequest("Vui lòng chọn ngựa và loại sự cố.");
        Horse horse = horseService.getById(horseId);
        if (horse.getLifeStatus() != LifeStatus.ACTIVE) {
            throw ApiException.badRequest("Chỉ báo sự cố cho ngựa đang ở trung tâm.");
        }
        CareAccess.checkCanViewHorse(horse, me);
        String text = description == null || description.isBlank() ? null : description.trim();
        if (text != null && text.length() > 1000) throw ApiException.badRequest("Mô tả tối đa 1000 ký tự.");
        if (type == IncidentType.OTHER && text == null) throw ApiException.badRequest("Vui lòng mô tả sự cố.");
        List<MultipartFile> files = photos == null ? List.of() : photos.stream().filter(f -> f != null && !f.isEmpty()).toList();
        if (files.isEmpty()) throw ApiException.badRequest("Vui lòng đính kèm ít nhất 1 ảnh.");
        if (files.size() > MAX_PHOTOS) throw ApiException.badRequest("Tối đa " + MAX_PHOTOS + " ảnh cho một sự cố.");
        for (MultipartFile f : files) {
            if (!PHOTO_TYPES.contains(f.getContentType())) throw ApiException.badRequest("Ảnh chỉ nhận JPG hoặc PNG.");
            if (f.getSize() > MAX_PHOTO_BYTES) throw ApiException.badRequest("Mỗi ảnh tối đa 5 MB.");
        }

        User groom = userRepository.getReferenceById(me.id());
        Incident incident = Incident.builder().horse(horse).reportedBy(groom).incidentType(type).description(text)
                .urgent(type.urgent()).reportedAt(LocalDateTime.now()).build();
        for (MultipartFile f : files) {
            CloudinaryService.Asset asset = cloudinary.upload(f, true);
            cloudinary.trackReplacement(asset, null); // xoá ảnh nếu transaction lỗi
            incident.getPhotos().add(IncidentPhoto.builder().incident(incident).photoUrl(asset.url())
                    .publicId(asset.publicId()).build());
        }
        incident = incidentRepository.save(incident);

        String title = (incident.isUrgent() ? "Sự cố KHẨN: " : "Sự cố mới: ") + type.label() + " - " + horse.getName();
        String content = "Ngựa " + horse.getName() + (horse.getStall() == null ? "" : " (ô " + horse.getStall().getCode() + ")")
                + ": " + type.label() + (text == null ? "" : ". " + text);
        User vet = horse.getVet();
        if (vet != null && vet.isActive()) {
            notificationService.notify(vet, title, content, LINK_VET + incident.getId());
        } else {
            notificationService.notifyRole(RoleCode.VETERINARIAN, title, content, LINK_VET + incident.getId());
        }
        auditLogService.log(groom, "INCIDENT_REPORT", "incidents", incident.getId(),
                type.label() + (incident.isUrgent() ? " (khẩn)" : "") + " - ngựa " + horse.getCode());
        return IncidentResponse.from(incident);
    }

    /** Hộp thư sự cố: bác sĩ, Club Manager, HLV xem hết; Groom xem sự cố của ngựa mình chăm hoặc mình báo. */
    @Transactional(readOnly = true)
    public PageResponse<IncidentResponse> list(AuthUser me, IncidentStatus status, Long horseId, Boolean urgent,
                                               int page, int size) {
        Long groomId = me.role() == RoleCode.GROOM ? me.id() : null;
        return PageResponse.of(incidentRepository.search(status, horseId, urgent, groomId,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100))), IncidentResponse::from);
    }

    @Transactional(readOnly = true)
    public IncidentResponse get(AuthUser me, Long id) {
        return IncidentResponse.from(readable(me, id));
    }

    /** Bác sĩ nhận xử lý: báo lại cho Groom đã báo. */
    @Transactional
    public IncidentResponse acknowledge(AuthUser me, Long id) {
        Incident i = lockIncident(id);
        if (i.getStatus() != IncidentStatus.OPEN) throw ApiException.conflict("Sự cố này đã có bác sĩ nhận xử lý.");
        User vet = userRepository.getReferenceById(me.id());
        i.setStatus(IncidentStatus.IN_PROGRESS);
        i.setHandledBy(vet);
        i.setHandledAt(LocalDateTime.now());
        notificationService.notify(i.getReportedBy(), "Bác sĩ đã nhận xử lý sự cố",
                i.getIncidentType().label() + " - ngựa " + i.getHorse().getName() + ".", LINK_GROOM + i.getId());
        return IncidentResponse.from(i);
    }

    /** Bác sĩ đóng sự cố kèm ghi chú xử lý. */
    @Transactional
    public IncidentResponse close(AuthUser me, Long id, String note) {
        Incident i = lockIncident(id);
        if (i.getStatus() == IncidentStatus.IN_PROGRESS && !i.getHandledBy().getId().equals(me.id())) {
            throw ApiException.forbidden("Chỉ bác sĩ đã tiếp nhận mới được đóng sự cố.");
        }
        if (i.getStatus() == IncidentStatus.CLOSED) throw ApiException.conflict("Sự cố này đã đóng.");
        User vet = userRepository.findById(me.id()).orElseThrow();
        i.setStatus(IncidentStatus.CLOSED);
        i.setHandledBy(vet);
        i.setHandledAt(LocalDateTime.now());
        i.setHandlingNote(note.trim());
        auditLogService.log(vet, "INCIDENT_CLOSE", "incidents", i.getId(), note.trim());
        notificationService.notify(i.getReportedBy(), "Sự cố đã được xử lý",
                i.getIncidentType().label() + " - ngựa " + i.getHorse().getName() + ": " + note.trim(),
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
            var stall = i.getHorse().getStall();
            boolean myHorse = stall != null && stall.getGroom() != null && stall.getGroom().getId().equals(me.id());
            if (!mine && !myHorse) throw ApiException.notFound("Không tìm thấy sự cố.");
        }
        return i;
    }
}
