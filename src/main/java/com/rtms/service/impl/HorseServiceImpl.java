package com.rtms.service.impl;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.CommitmentConfirmation;
import com.rtms.dto.request.AdmitRequest;
import com.rtms.dto.request.ScheduleArrivalRequest;
import com.rtms.dto.request.SaveHorseRequest;
import com.rtms.dto.response.AdmissionResponse;
import com.rtms.dto.response.HorseDocumentResponse;
import com.rtms.dto.response.HorseMedicalHistoryResponse;
import com.rtms.dto.response.HorseResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.HorseAdmission;
import com.rtms.entity.HorseDocument;
import com.rtms.entity.User;
import com.rtms.entity.enums.AdmissionStatus;
import com.rtms.entity.enums.DocumentType;
import com.rtms.entity.enums.ExamType;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.HorseRegistrationStatus;
import com.rtms.entity.enums.HorseSex;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseAdmissionRepository;
import com.rtms.repository.HorseDocumentRepository;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.MedicalRecordRepository;
import com.rtms.repository.IncidentRepository;
import com.rtms.entity.enums.IncidentStatus;
import com.rtms.repository.StallRepository;
import com.rtms.repository.UserRepository;
import com.rtms.response.PageResponse;
import com.rtms.service.AdmissionService;
import com.rtms.service.CloudinaryService;
import com.rtms.service.HorseAdmissionAge;
import com.rtms.service.HorseService;
import com.rtms.service.HorseTreatmentService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
@Transactional
public class HorseServiceImpl implements HorseService {

    private static final Set<LifeStatus> IN_CARE = EnumSet.of(LifeStatus.ACTIVE, LifeStatus.PENDING_ADMISSION);

    private final HorseRepository horses;
    private final UserRepository users;
    private final HorseDocumentRepository documents;
    private final com.rtms.repository.CareTaskRepository careTasks;
    private final CloudinaryService cloudinary;
    private final StallRepository stalls;
    private final AdmissionService admissionService;
    private final HorseAdmissionAge admissionAge;
    private final HorseAdmissionRepository admissions;
    private final MedicalRecordRepository medicalRecords;
    private final IncidentRepository incidents;
    private final org.springframework.context.ApplicationEventPublisher events;

    @Transactional(readOnly = true)
    @Override
    public PageResponse<HorseResponse> list(AuthUser user,
                                            String search,
                                            LifeStatus status,
                                            HorseRegistrationStatus registrationStatus,
                                            HealthStatus healthStatus,
                                            int page,
                                            int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw ApiException.badRequest("Trang phải từ 0, kích thước trang từ 1 đến 100.");
        }
        Specification<Horse> spec = (root, q, cb) -> {
            List<Predicate> conditions = new ArrayList<>();
            conditions.add(cb.isFalse(root.get("deleted")));
            if (user.role() == RoleCode.HORSE_OWNER) {
                conditions.add(cb.equal(root.get("owner").get("id"), user.id()));
            } else if (user.role() == RoleCode.CLUB_MANAGER) {
                conditions.add(cb.or(
                        cb.isNull(root.get("registrationStatus")),
                        cb.notEqual(root.get("registrationStatus"), HorseRegistrationStatus.DRAFT)));
            } else {
                conditions.add(cb.or(
                        cb.isNull(root.get("registrationStatus")),
                        cb.equal(root.get("registrationStatus"), HorseRegistrationStatus.APPROVED)));
            }
            if (user.role() == RoleCode.VETERINARIAN) {
                conditions.add(vetCares(root, q, cb, user.id()));
            }
            if (registrationStatus != null) {
                if (registrationStatus == HorseRegistrationStatus.APPROVED) {
                    conditions.add(cb.or(
                            cb.isNull(root.get("registrationStatus")),
                            cb.equal(root.get("registrationStatus"), registrationStatus)));
                } else {
                    conditions.add(cb.equal(root.get("registrationStatus"), registrationStatus));
                }
            }
            if (status != null) {
                conditions.add(cb.equal(root.get("lifeStatus"), status));
            }
            if (healthStatus != null) {
                conditions.add(cb.equal(root.get("healthStatus"), healthStatus));
            }
            if (search != null && !search.isBlank()) {
                String term = "%" + search.trim().toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_") + "%";
                conditions.add(cb.or(
                        cb.like(cb.lower(root.get("name")), term, '\\'),
                        cb.like(cb.lower(root.get("code")), term, '\\'),
                        cb.like(root.get("microchipId"), term, '\\')));
            }
            return cb.and(conditions.toArray(Predicate[]::new));
        };
        return PageResponse.of(
                horses.findAll(spec, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id"))),
                HorseResponse::from);
    }

    @Override
    public Horse getById(Long id) {
        return horses.findById(id)
                .filter(h -> !h.isDeleted())
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
    }

    private Horse accessible(Long id, AuthUser user, boolean write) {
        Horse h = write
                ? horses.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."))
                : getById(id);
        if (user.role() == RoleCode.HORSE_OWNER) {
            if (h.getOwner() == null || !h.getOwner().getId().equals(user.id())) {
                throw ApiException.forbidden("Bạn không có quyền truy cập ngựa này.");
            }
            if (write && !editable(h)) {
                throw ApiException.conflict("Chỉ được sửa hồ sơ nháp hoặc bị từ chối. Hồ sơ đang chờ duyệt hoặc đã duyệt không được thay đổi.");
            }
        } else if (write) {
            throw ApiException.forbidden("Chỉ chủ ngựa được sửa hồ sơ; quản lý chỉ duyệt hoặc từ chối yêu cầu.");
        } else if (user.role() == RoleCode.CLUB_MANAGER) {
            if (registrationStatus(h) == HorseRegistrationStatus.DRAFT) {
                throw ApiException.notFound("Không tìm thấy ngựa.");
            }
        } else if (registrationStatus(h) != HorseRegistrationStatus.APPROVED) {
            throw ApiException.forbidden("Bạn không có quyền xem hồ sơ chưa được duyệt.");
        }
        return h;
    }

    private HorseRegistrationStatus registrationStatus(Horse h) {
        return h.getRegistrationStatus() == null ? HorseRegistrationStatus.APPROVED : h.getRegistrationStatus();
    }

    private boolean editable(Horse h) {
        return registrationStatus(h) == HorseRegistrationStatus.DRAFT
                || registrationStatus(h) == HorseRegistrationStatus.REJECTED;
    }

    @Override
    @Transactional(readOnly = true)
    public HorseResponse get(Long id, AuthUser user) {
        return HorseResponse.from(accessible(id, user, false));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<HorseMedicalHistoryResponse> medicalHistory(Long id, AuthUser user, boolean weightsOnly,
                                                                     int page, int size) {
        requireHistoryAccess(id, user);
        if (page < 0 || size < 1 || size > 100) {
            throw ApiException.badRequest("Trang phải từ 0, kích thước trang từ 1 đến 100.");
        }
        var pageable = PageRequest.of(page, size);
        var result = weightsOnly
                ? medicalRecords.findByHorse_IdAndWeightKgIsNotNullOrderByExamDateDescIdDesc(id, pageable)
                : medicalRecords.findByHorse_IdOrderByExamDateDescIdDesc(id, pageable);
        return PageResponse.of(result, HorseMedicalHistoryResponse::from);
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.List<com.rtms.dto.response.MedicationDoseResponse> medicationDoses(Long id, Long prescriptionId,
                                                                                    AuthUser user) {
        requireHistoryAccess(id, user);
        var now = java.time.LocalDateTime.now();
        return careTasks.findByHorse_IdAndPrescriptionIdOrderByTaskDateAscDueTimeAsc(id, prescriptionId).stream()
                .map(t -> com.rtms.dto.response.MedicationDoseResponse.from(t, now)).toList();
    }

    /** Ai được xem bệnh án của ngựa thì xem được lịch cho thuốc của ngựa đó. */
    private void requireHistoryAccess(Long id, AuthUser user) {
        if (user.role() == RoleCode.HEAD_TRAINER) {
            accessible(id, user, false);
        } else if (user.role() == RoleCode.VETERINARIAN) {
            Horse horse = getById(id);
            boolean treatsHorse = horse.getLifeStatus() == LifeStatus.ACTIVE
                    && ((horse.getVet() != null && horse.getVet().getId().equals(user.id()))
                    || HorseTreatmentService.needsFollowUp(horse)
                    || incidents.existsByHorse_IdAndHandledBy_IdAndStatus(id, user.id(), IncidentStatus.IN_PROGRESS)
                    || medicalRecords.existsByHorse_IdAndVet_IdAndExamType(id, user.id(), ExamType.INCIDENT)
                    || medicalRecords.existsByHorse_IdAndVet_IdAndExamType(id, user.id(), ExamType.FOLLOW_UP));
            if (!treatsHorse) requireRecordAccess(id, user);
        } else {
            requireRecordAccess(id, user);
        }
    }

/**
     * Ngựa một bác sĩ thấy trong danh sách: ngựa mình phụ trách, ngựa chưa có bác sĩ phụ trách (ai cũng có thể nhận), ngựa mình đang xử lý sự cố, ngựa mình đã khám sự cố
     * hoặc tái khám, ngựa mình được giao khám nhập chuồng. Khám định kỳ theo khu và sự cố mới có màn hình riêng.
     */
    private static Predicate vetCares(jakarta.persistence.criteria.Root<Horse> root,
                                      jakarta.persistence.criteria.CriteriaQuery<?> q,
                                      jakarta.persistence.criteria.CriteriaBuilder cb, Long vetId) {
        var incident = q.subquery(Long.class);
        var i = incident.from(com.rtms.entity.Incident.class);
        incident.select(i.get("id")).where(cb.equal(i.get("horse"), root), cb.equal(i.get("handledBy").get("id"), vetId),
                cb.equal(i.get("status"), IncidentStatus.IN_PROGRESS));
        var exam = q.subquery(Long.class);
        var m = exam.from(com.rtms.entity.MedicalRecord.class);
        exam.select(m.get("id")).where(cb.equal(m.get("horse"), root), cb.equal(m.get("vet").get("id"), vetId),
                m.get("examType").in(ExamType.INCIDENT, ExamType.FOLLOW_UP));
        var admission = q.subquery(Long.class);
        var a = admission.from(HorseAdmission.class);
        admission.select(a.get("id")).where(cb.equal(a.get("horse"), root), cb.equal(a.get("assignedVet").get("id"), vetId),
                a.get("status").in(AdmissionStatus.SCHEDULED, AdmissionStatus.ADMITTED));
        return cb.or(cb.isNull(root.get("vet")), cb.equal(root.get("vet").get("id"), vetId),
                cb.exists(incident), cb.exists(exam), cb.exists(admission));
    }

    private void requireRecordAccess(Long id, AuthUser user) {
        switch (user.role()) {
            case CLUB_MANAGER, HORSE_OWNER -> accessible(id, user, false);
            case VETERINARIAN -> {
                getById(id);
                if (!admissions.existsByHorse_IdAndAssignedVet_IdAndStatusIn(id, user.id(),
                        List.of(AdmissionStatus.SCHEDULED, AdmissionStatus.ADMITTED))) {
                    throw ApiException.forbidden("Chỉ bác sĩ được giao khám nhập chuồng mới có quyền xem.");
                }
            }
            default -> throw ApiException.forbidden("Bạn không có quyền xem giấy tờ hoặc bệnh án ngựa.");
        }
    }

    @Override
    public HorseResponse create(SaveHorseRequest r, AuthUser user) {
        if (user.role() == RoleCode.CLUB_MANAGER) {
            reviewer(user);
        } else if (user.role() != RoleCode.HORSE_OWNER) {
            throw ApiException.forbidden("Chỉ chủ ngựa hoặc quản lý được tạo hồ sơ.");
        }
        Horse h = new Horse();
        apply(h, r, user);
        h.setLifeStatus(LifeStatus.PENDING_ADMISSION);
        h.setRegistrationStatus(HorseRegistrationStatus.DRAFT);
        horses.saveAndFlush(h);
        if (h.getId() > 9999999) {
            throw ApiException.conflict("Đã vượt giới hạn mã ngựa.");
        }
        h.setCode(String.format("HR-%04d", h.getId()));
        return HorseResponse.from(h);
    }

    @Override
    public HorseResponse update(Long id, SaveHorseRequest r, AuthUser user) {
        Horse h;
        if (user.role() == RoleCode.CLUB_MANAGER) {
            reviewer(user);
            h = horses.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
            if (!editable(h) || h.getLifeStatus() == LifeStatus.ACTIVE || h.getStall() != null) {
                throw ApiException.conflict("Chỉ được sửa hồ sơ nháp hoặc bị từ chối chưa nhập chuồng.");
            }
            if (r.ownerId() != null && (h.getOwner() == null || !r.ownerId().equals(h.getOwner().getId()))) {
                throw ApiException.conflict("Không được chuyển chủ sở hữu qua thao tác sửa hồ sơ.");
            }
        } else {
            h = accessible(id, user, true);
        }
        if (h.isExternal() != r.external()) {
            throw ApiException.conflict("Không được đổi loại ngựa sau khi tạo.");
        }
        apply(h, r, user);
        horses.flush();
        return HorseResponse.from(h);
    }

    @Override
    public HorseResponse submit(Long id, AuthUser user, CommitmentConfirmation confirmation) {
        admissionService.submitForHorse(user, id, confirmation);
        return HorseResponse.from(getById(id));
    }

    @Override
    public HorseResponse cancel(Long id, String reason, AuthUser user) {
        if (user.role() != RoleCode.HORSE_OWNER) {
            throw ApiException.forbidden("Chỉ chủ ngựa được hủy hồ sơ qua chức năng này.");
        }
        Horse horse = accessible(id, user, false);
        HorseAdmission admission = admissions.findFirstByHorse_IdOrderByIdDesc(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy hồ sơ nhập chuồng."));
        admissionService.cancel(user, admission.getId(), reason);
        return HorseResponse.from(horse);
    }

    private User reviewer(AuthUser user) {
        if (user.role() != RoleCode.CLUB_MANAGER) {
            throw ApiException.forbidden("Chỉ quản lý được duyệt yêu cầu thêm ngựa.");
        }
        return users.findById(user.id())
                .filter(u -> u.isActive() && u.getRole().getCode() == RoleCode.CLUB_MANAGER)
                .orElseThrow(() -> ApiException.forbidden("Tài khoản quản lý không hợp lệ hoặc đã ngừng hoạt động."));
    }

    private Horse submittedForReview(Long id) {
        Horse h = horses.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        if (registrationStatus(h) != HorseRegistrationStatus.SUBMITTED) {
            throw ApiException.conflict("Chỉ được duyệt hoặc từ chối hồ sơ đang chờ duyệt.");
        }
        return h;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AvailableStall> availableStalls(AuthUser user) {
        reviewer(user);
        return stalls.findAvailableForAdmission().stream()
                .map(s -> new AvailableStall(s.getId(), s.getCode(), s.getArea().getName()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AdmissionResponse> review(Long id, AuthUser user) {
        accessible(id, user, false);
        var latest = user.role() == RoleCode.HORSE_OWNER
                ? admissions.findFirstByHorse_IdOrderByIdDesc(id)
                : admissions.findFirstByHorse_IdAndStatusNotOrderByIdDesc(id, AdmissionStatus.DRAFT);
        return latest.map(a -> admissionService.get(user, a.getId()));
    }

    @Override
    public AdmissionResponse approveDossier(Long id, AuthUser user) {
        reviewer(user);
        return admissionService.approveDossier(user, submittedAdmission(submittedForReview(id)).getId());
    }

    @Override
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public HorseResponse referToVet(Long id, ScheduleArrivalRequest request, AuthUser user) {
        reviewer(user);
        Horse horse = submittedForReview(id);
        if (horse.getStall() != null || horse.getLifeStatus() == LifeStatus.ACTIVE) {
            throw ApiException.conflict("Ngựa đã được nhập chuồng.");
        }
        if (horse.getPhotoUrl() == null || horse.getPhotoUrl().isBlank() || horse.isExternal()
                || horse.getOwner() == null || !horse.getOwner().isActive()) {
            throw ApiException.conflict("Hồ sơ phải có ảnh và chủ ngựa đang hoạt động để được duyệt.");
        }
        HorseAdmission admission = submittedAdmission(horse);
        admissionService.scheduleArrival(user, admission.getId(), request.arrivalDate(),
                request.skipReason(), request.stallId(), request.shiftType(), request.vetId());
        return HorseResponse.from(horse);
    }

    private HorseAdmission submittedAdmission(Horse horse) {
        HorseAdmission admission = admissions.findTopByHorse_IdOrderByIdDesc(horse.getId())
                .filter(a -> a.getStatus() != AdmissionStatus.REJECTED && a.getStatus() != AdmissionStatus.CANCELLED)
                .orElseGet(() -> admissions.save(HorseAdmission.builder().horse(horse)
                        .submittedAt(horse.getRegistrationSubmittedAt()).status(AdmissionStatus.SUBMITTED).build()));
        if (admission.isEditableByOwner()) {
            admission.setStatus(AdmissionStatus.SUBMITTED);
            admission.setReviewedBy(null);
            admission.setSubmittedAt(horse.getRegistrationSubmittedAt());
        }
        return admission;
    }

    @Override
    public HorseResponse approveWithStaff(Long id, AdmitRequest request, AuthUser user) {
        reviewer(user);
        Horse horse = submittedForReview(id);
        HorseAdmission admission = admissions.findTopByHorse_IdOrderByIdDesc(id)
                .filter(a -> a.getStatus() == AdmissionStatus.SCHEDULED || a.isWaitingForStaffAfterExam())
                .orElseThrow(() -> ApiException.conflict("Cần chuyển hồ sơ cho thú y và có kết quả khám trước khi xếp chuồng."));
        admissionService.admit(user, admission.getId(), request.stallId(), request.trainerId(), request.vetId());
        return HorseResponse.from(horse);
    }

    @Override
    public HorseResponse reject(Long id, String reason, AuthUser user) {
        User manager = reviewer(user);
        if (reason == null || reason.isBlank() || reason.trim().length() > 500) {
            throw ApiException.badRequest("Vui lòng nhập lý do từ chối từ 1 đến 500 ký tự.");
        }
        Horse h = submittedForReview(id);
        var pending = admissions.findTopByHorse_IdOrderByIdDesc(id)
                .filter(a -> a.getStatus() == AdmissionStatus.SCHEDULED || a.getStatus() == AdmissionStatus.SUBMITTED
                        || a.getStatus() == AdmissionStatus.WAITING_STALL);
        if (pending.isPresent()) {
            admissionService.reject(user, pending.get().getId(), reason);
            return HorseResponse.from(h);
        }
        h.setRegistrationStatus(HorseRegistrationStatus.REJECTED);
        h.setRegistrationReviewReason(reason.trim());
        h.setRegistrationReviewedBy(manager);
        h.setRegistrationReviewedAt(LocalDateTime.now());
        h.setLifeStatus(LifeStatus.NOT_ADMITTED);
        horses.flush();
        return HorseResponse.from(h);
    }

    private void apply(Horse h, SaveHorseRequest r, AuthUser user) {
        if (r.microchipId() != null && horses.existsByMicrochipIdAndIdNot(
                r.microchipId(), h.getId() == null ? -1L : h.getId())) {
            throw ApiException.conflict("Mã microchip đã tồn tại.");
        }
        if (r.external()) {
            throw ApiException.forbidden("Chủ ngựa chỉ được gửi hồ sơ ngựa của mình, không được tạo ngựa bên ngoài.");
        }
        Long ownerId = user.role() == RoleCode.HORSE_OWNER ? user.id() : r.ownerId();
        if (user.role() == RoleCode.CLUB_MANAGER && ownerId == null && h.getOwner() != null) {
            ownerId = h.getOwner().getId();
        }
        if (user.role() == RoleCode.HORSE_OWNER && r.ownerId() != null && !r.ownerId().equals(user.id())) {
            throw ApiException.forbidden("Không được tạo hoặc chuyển ngựa cho người khác.");
        }
        User owner = null;
        if (ownerId != null) {
            owner = users.findById(ownerId).orElseThrow(() -> ApiException.notFound("Không tìm thấy chủ ngựa."));
            if (owner.getRole().getCode() != RoleCode.HORSE_OWNER || !owner.isActive()) {
                throw ApiException.badRequest("Chủ ngựa phải là tài khoản chủ ngựa đang hoạt động.");
            }
        }
        if (!r.external() && owner == null) {
            throw ApiException.badRequest("Ngựa phải có chủ sở hữu.");
        }
        // Hồ sơ nháp cũ có thể để trống ngày sinh, nhưng phải bổ sung trước khi nộp.
        if (r.birthDate() != null) {
            admissionAge.requireEligible(r.birthDate());
        }
        Horse sire = parent(r.sireId(), h.getId(), true);
        Horse dam = parent(r.damId(), h.getId(), false);
        h.setName(r.name().trim());
        h.setBreed(r.breed());
        h.setBirthDate(r.birthDate());
        h.setSex(r.sex());
        h.setColor(r.color());
        h.setMicrochipId(r.microchipId());
        h.setRegistrationNo(r.registrationNo());
        h.setSire(sire);
        h.setDam(dam);
        h.setExternal(r.external());
        h.setOwner(owner);
        h.setWeightKg(r.weightKg());
        h.setDeclaredMedicalHistory(r.declaredMedicalHistory());
        if (h.getBirthDate() != null) {
            for (Horse parent : new Horse[]{sire, dam}) {
                if (parent != null && parent.getBirthDate() != null
                        && !parent.getBirthDate().isBefore(h.getBirthDate())) {
                    throw ApiException.badRequest("Ngày sinh ngựa phải sau ngày sinh bố mẹ.");
                }
            }
        }
    }

    private Horse parent(Long id, Long child, boolean sire) {
        if (id == null) {
            return null;
        }
        String parentName = sire ? "ngựa bố" : "ngựa mẹ";
        if (id < 1) {
            throw ApiException.badRequest("ID " + parentName + " phải lớn hơn 0; để trống nếu chưa có thông tin.");
        }
        Horse h = horses.findById(id)
                .filter(parent -> !parent.isDeleted())
                .orElseThrow(() -> ApiException.badRequest(
                        "Không tìm thấy " + parentName + " có ID " + id
                                + ". Hãy chọn ID đã có hoặc để trống nếu chưa có thông tin."));
        if (h.getSex() != (sire ? HorseSex.MALE : HorseSex.FEMALE)) {
            throw ApiException.badRequest("Giới tính ngựa bố/mẹ không hợp lệ.");
        }
        if (child != null) {
            checkCycle(h, child, new HashSet<>());
        }
        return h;
    }

    private void checkCycle(Horse h, Long child, Set<Long> seen) {
        if (h == null) {
            return;
        }
        if (h.getId().equals(child)) {
            throw ApiException.badRequest("Phả hệ không được tạo vòng lặp.");
        }
        if (!seen.add(h.getId())) {
            return;
        }
        checkCycle(h.getSire(), child, seen);
        checkCycle(h.getDam(), child, seen);
    }

    @Override
    public void delete(Long id, AuthUser user) {
        Horse h;
        if (user.role() == RoleCode.CLUB_MANAGER) {
            h = horses.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
            if (registrationStatus(h) != HorseRegistrationStatus.APPROVED) {
                throw ApiException.conflict("Quản lý cần duyệt hoặc từ chối yêu cầu; chủ ngựa quản lý hồ sơ nháp.");
            }
        } else {
            h = accessible(id, user, true);
        }
        if (h.getLifeStatus() == LifeStatus.ACTIVE || h.getStall() != null) {
            throw ApiException.conflict("Cần hoàn tất xuất chuồng trước khi xóa ngựa.");
        }
        if (horses.existsBySireIdOrDamId(id, id)) {
            throw ApiException.conflict("Ngựa đang được tham chiếu trong phả hệ.");
        }
        h.setDeleted(true);
    }

    @Override
    public HorseResponse photo(Long id, AuthUser user, MultipartFile file) {
        Horse h = accessible(id, user, true);
        var old = new CloudinaryService.Asset(h.getPhotoUrl(), h.getPhotoPublicId(), "image");
        var asset = cloudinary.upload(file, true);
        cloudinary.trackReplacement(asset, old);
        h.setPhotoUrl(asset.url());
        h.setPhotoPublicId(asset.publicId());
        horses.flush();
        return HorseResponse.from(h);
    }

    @Override
    public void deletePhoto(Long id, AuthUser user) {
        Horse h = accessible(id, user, true);
        cloudinary.trackReplacement(null, new CloudinaryService.Asset(h.getPhotoUrl(), h.getPhotoPublicId(), "image"));
        h.setPhotoUrl(null);
        h.setPhotoPublicId(null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<HorseDocumentResponse> documents(Long id, AuthUser user) {
        requireRecordAccess(id, user);
        var horseDocuments = documents.findByHorseIdOrderByUploadedAtDesc(id).stream()
                .map(HorseDocumentResponse::from);
        return Stream.concat(horseDocuments, admissionService.documentsForHorse(user, id).stream())
                .sorted(Comparator.comparing(HorseDocumentResponse::uploadedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public AdmissionService.DocumentFile documentFile(Long id, Long documentId, AuthUser user) {
        requireRecordAccess(id, user);
        var document = findDocument(id, documentId);
        return new AdmissionService.DocumentFile(cloudinary.open(document.getFileUrl()), null, document.getFileName());
    }

    @Override
    public HorseDocumentResponse document(Long id, Long documentId, DocumentType type, MultipartFile file, AuthUser user) {
        Horse h = accessible(id, user, true);
        HorseDocument d = documentId == null ? new HorseDocument() : findDocument(id, documentId);
        var old = d.getId() == null ? null : new CloudinaryService.Asset(d.getFileUrl(), d.getPublicId(), d.getResourceType());
        var asset = cloudinary.upload(file, false);
        cloudinary.trackReplacement(asset, old);
        d.setHorse(h);
        d.setDocType(type);
        d.setFileUrl(asset.url());
        d.setPublicId(asset.publicId());
        d.setResourceType(asset.resourceType());
        String name = Optional.ofNullable(file.getOriginalFilename()).orElse("document").replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        d.setFileName(name.length() > 255 ? name.substring(name.length() - 255) : name);
        return HorseDocumentResponse.from(documents.saveAndFlush(d));
    }

    private HorseDocument findDocument(Long horseId, Long id) {
        return documents.findByIdAndHorseId(id, horseId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy giấy tờ của ngựa."));
    }

    @Override
    public void deleteDocument(Long id, Long docId, AuthUser user) {
        accessible(id, user, true);
        HorseDocument d = findDocument(id, docId);
        cloudinary.trackReplacement(null, new CloudinaryService.Asset(d.getFileUrl(), d.getPublicId(), d.getResourceType()));
        documents.delete(d);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Horse> horsesOfTrainer(Long trainerId) {
        return horses.findByTrainer_IdAndLifeStatusInOrderByName(trainerId, IN_CARE);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Horse> horsesOfVet(Long vetId) {
        return horses.findByVet_IdAndLifeStatusInOrderByName(vetId, IN_CARE);
    }

    /** Số ngựa còn ở trung tâm hoặc chờ nhập chuồng của chủ ngựa. */
    @Override
    @Transactional(readOnly = true)
    public long countOwnerHorsesInCare(Long ownerId) {
        return horses.countByOwner_IdAndLifeStatusIn(ownerId, IN_CARE);
    }

    /** Chuyển ngựa đang phụ trách của HLV cũ sang HLV mới. Trả về số ngựa. */
    @Override
    @Transactional
    public int handOverTrainer(Long fromTrainerId, User to) {
        List<Horse> horses = horsesOfTrainer(fromTrainerId);
        horses.forEach(h -> {
            h.setTrainer(to);
            events.publishEvent(new com.rtms.service.HorseTrainerChanged(h.getId(), fromTrainerId, to == null ? null : to.getId()));
        });
        return horses.size();
    }

    /** Chuyển ngựa đang phụ trách của bác sĩ thú y cũ sang bác sĩ mới. Trả về số ngựa. */
    @Override
    @Transactional
    public int handOverVet(Long fromVetId, User to) {
        List<Horse> horses = horsesOfVet(fromVetId);
        horses.forEach(h -> h.setVet(to));
        return horses.size();
    }

    /** Ngựa đang ở trung tâm và có ô chuồng, kèm khu và Groom phụ trách (Flow 04). */
    @Override
    @Transactional(readOnly = true)
    public List<Horse> activeInStalls() {
        return horses.findInStallsByLifeStatus(LifeStatus.ACTIVE);
    }
}
