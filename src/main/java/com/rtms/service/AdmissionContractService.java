package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.ContractRequests;
import com.rtms.entity.AdmissionContract;
import com.rtms.entity.ContractSignature;
import com.rtms.entity.ContractTerms;
import com.rtms.entity.ContractVersion;
import com.rtms.entity.HorseAdmission;
import com.rtms.entity.User;
import com.rtms.entity.enums.AdmissionStatus;
import com.rtms.entity.enums.ContractSignerRole;
import com.rtms.entity.enums.ContractStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.AdmissionContractRepository;
import com.rtms.repository.ContractSignatureRepository;
import com.rtms.repository.ContractVersionRepository;
import com.rtms.repository.HorseAdmissionRepository;
import com.rtms.repository.OwnerProfileRepository;
import com.rtms.repository.UserRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AdmissionContractService {

    static final String ACCEPTED_TERMS = "Tôi đã đọc và hiểu trách nhiệm của mình. "
            + "Tôi đồng ý với điều khoản bồi thường. Tôi đồng ý với nội dung phiên bản hợp đồng này.";
    private static final String VIETNAM_ZONE = "Asia/Ho_Chi_Minh";
    private static final ZoneId ZONE = ZoneId.of(VIETNAM_ZONE);
    private static final EnumSet<ContractStatus> UNSIGNED = EnumSet.of(ContractStatus.DRAFT,
            ContractStatus.PENDING_OWNER, ContractStatus.PENDING_MANAGER, ContractStatus.REVISION_REQUESTED);
    private static final EnumSet<AdmissionStatus> CONTRACT_ADMISSIONS = EnumSet.of(AdmissionStatus.SUBMITTED,
            AdmissionStatus.SCHEDULED, AdmissionStatus.WAITING_STALL, AdmissionStatus.ADMITTED);

    private final AdmissionContractRepository contracts;
    private final ContractVersionRepository versions;
    private final ContractSignatureRepository signatures;
    private final HorseAdmissionRepository admissions;
    private final OwnerProfileRepository profiles;
    private final UserRepository users;
    private final NotificationService notifications;
    private final AuditLogService audit;
    private final ContractDocument documents;

    public record VersionView(Long id, int number, String contentHash, String pdfHash,
                              ContractDocument.Snapshot content) {}
    public record SignatureView(Long signerId, ContractSignerRole role, String name, LocalDateTime signedAt,
                                LocalDateTime confirmedAt, String acceptedTerms) {}
    public record View(Long id, Long admissionId, ContractStatus status, Long ownerId, Long representativeId,
                       VersionView version, List<SignatureView> signatures, String revisionReason,
                       ContractRequests.EmergencyProposal emergencyProposal, LocalDateTime signedAt) {}
    public record Summary(Long id, Long admissionId, Long horseId, String horseName, ContractStatus status,
                          int currentVersion, Long representativeId, LocalDate signBy, LocalDate endsOn,
                          LocalDateTime signedAt) {}
    public record Pdf(int version, String hash, byte[] content) {}

    @Transactional
    public View create(AuthUser actor, long admissionId, ContractRequests.Save request) {
        User manager = activeUser(actor, RoleCode.CLUB_MANAGER);
        HorseAdmission admission = admissions.findForUpdate(admissionId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy hồ sơ nhập chuồng."));
        requireEligibleAdmission(admission);
        if (contracts.findByAdmission_Id(admissionId).isPresent()) {
            throw ApiException.conflict("Hồ sơ đã có hợp đồng. Hãy chỉnh sửa hợp đồng hiện tại.");
        }
        User owner = admission.getHorse().getOwner();
        if (owner == null || owner.getRole().getCode() != RoleCode.HORSE_OWNER) {
            throw ApiException.conflict("Hồ sơ chưa có tài khoản chủ ngựa.");
        }
        User representative = representative(request.representativeId(), manager);
        AdmissionContract contract = contracts.save(AdmissionContract.builder().admission(admission).owner(owner)
                .representative(representative).status(ContractStatus.DRAFT).currentVersion(1).build());
        ContractVersion version = saveVersion(contract, snapshot(contract, representative, terms(request.terms())));
        audit.log(manager, "CONTRACT_CREATE", "contracts", contract.getId(), "Tạo phiên bản 1.");
        return view(contract, version);
    }

    @Transactional(readOnly = true)
    public PageResponse<Summary> list(AuthUser actor, int page, int size) {
        if (page < 0 || size < 1 || size > 100) throw ApiException.badRequest("Thông số phân trang không hợp lệ.");
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id"));
        if (actor.role() == RoleCode.HORSE_OWNER) {
            return PageResponse.of(contracts.findByOwner_Id(actor.id(), pageable), this::summary);
        }
        requireManager(actor);
        return PageResponse.of(contracts.findAll(pageable), this::summary);
    }

    @Transactional(readOnly = true)
    public View get(AuthUser actor, long id) {
        AdmissionContract contract = readable(actor, id);
        return view(contract, current(contract));
    }

    @Transactional(readOnly = true)
    public java.util.Optional<View> getForAdmission(AuthUser actor, long admissionId) {
        HorseAdmission admission = admissions.findById(admissionId).orElseThrow(this::notFound);
        if (admission.getHorse().isDeleted()) throw notFound();
        if (actor.role() == RoleCode.HORSE_OWNER) {
            User owner = admission.getHorse().getOwner();
            if (owner == null || !owner.getId().equals(actor.id())) throw notFound();
        } else {
            requireManager(actor);
            if (admission.getStatus() == AdmissionStatus.DRAFT) throw notFound();
        }
        return contracts.findByAdmission_Id(admissionId).map(contract -> view(contract, current(contract)));
    }

    @Transactional
    public View update(AuthUser actor, long id, ContractRequests.Save request) {
        User manager = activeUser(actor, RoleCode.CLUB_MANAGER);
        AdmissionContract contract = locked(id);
        requireEligibleAdmission(contract.getAdmission());
        ContractVersion previous = current(contract);
        ContractStatus status = statusAt(contract, previous, LocalDate.now(ZONE));
        if (status == ContractStatus.PENDING_OWNER || status == ContractStatus.PENDING_MANAGER) {
            throw ApiException.conflict("Hãy chuyển hợp đồng sang yêu cầu chỉnh sửa trước khi sửa phiên bản đang chờ ký.");
        }
        User representative = representative(request.representativeId(), contract.getRepresentative());
        ContractDocument.Snapshot content = snapshot(contract, representative, terms(request.terms()));
        if (ContractDocument.sha256(documents.serialize(content)).equals(previous.getContentHash())) {
            return view(contract, previous);
        }
        contract.setRepresentative(representative);
        contract.setCurrentVersion(contract.getCurrentVersion() + 1);
        contract.setStatus(ContractStatus.DRAFT);
        contract.setSignedAt(null);
        contract.setRevisionReason(null);
        contract.setRevisionProposalJson(null);
        ContractVersion version = saveVersion(contract, content);
        audit.log(manager, "CONTRACT_REVISE", "contracts", id, "Tạo phiên bản " + version.getVersionNumber() + ".");
        return view(contract, version);
    }

    @Transactional
    public View send(AuthUser actor, long id) {
        User manager = activeUser(actor, RoleCode.CLUB_MANAGER);
        AdmissionContract contract = locked(id);
        requireEligibleAdmission(contract.getAdmission());
        ContractVersion version = current(contract);
        requireStatus(contract, version, ContractStatus.DRAFT);
        requireOwner(contract, contract.getOwner().getId());
        if (!contract.getOwner().isActive()) throw ApiException.conflict("Tài khoản chủ ngựa đang ngừng hoạt động.");
        representative(contract.getRepresentative().getId(), contract.getRepresentative());
        contract.setStatus(ContractStatus.PENDING_OWNER);
        notifications.notify(contract.getOwner(), "Hợp đồng nhập chuồng cần ký",
                "Vui lòng đọc và ký phiên bản " + version.getVersionNumber() + ".", ownerLink(contract));
        audit.log(manager, "CONTRACT_SEND", "contracts", id, "Gửi phiên bản " + version.getVersionNumber() + ".");
        return view(contract, version);
    }

    @Transactional
    public View sign(AuthUser actor, long id, ContractRequests.Sign request) {
        AdmissionContract contract = locked(id);
        ContractSignerRole side = signerRole(actor, contract);
        User signer = activeUser(actor, side == ContractSignerRole.OWNER ? RoleCode.HORSE_OWNER : RoleCode.CLUB_MANAGER);
        requireEligibleAdmission(contract.getAdmission());
        ContractVersion version = current(contract);
        if (!version.getId().equals(request.versionId()) || !version.getContentHash().equalsIgnoreCase(request.contentHash())) {
            throw ApiException.conflict("Phiên bản hợp đồng đã thay đổi. Vui lòng tải lại nội dung trước khi ký.");
        }
        requireStatus(contract, version,
                side == ContractSignerRole.OWNER ? ContractStatus.PENDING_OWNER : ContractStatus.PENDING_MANAGER);
        List<ContractSignature> recorded = signatures.findByVersion_IdOrderBySignedAtAscIdAsc(version.getId());
        if (recorded.stream().anyMatch(s -> s.getSignerRole() == side || s.getSigner().getId().equals(signer.getId()))) {
            throw ApiException.conflict("Bạn đã ký phiên bản này.");
        }
        if (side == ContractSignerRole.CLUB_REPRESENTATIVE
                && (recorded.size() != 1 || !matches(recorded.getFirst(), contract, version, ContractSignerRole.OWNER))) {
            throw ApiException.conflict("Chủ ngựa chưa ký phiên bản này.");
        }
        if (!request.acknowledgesResponsibilities() || !request.acceptsCompensation() || !request.acceptsContract()) {
            throw ApiException.badRequest("Vui lòng xác nhận đủ các điều khoản trước khi ký.");
        }
        var content = documents.frozenSnapshot(version.getSnapshotJson(), version.getContentHash());
        LocalDateTime now = LocalDateTime.now(ZONE);
        ContractSignature signature = signatures.save(ContractSignature.builder().version(version).signer(signer)
                .signerRole(side).signerName(side == ContractSignerRole.OWNER ? content.owner().name() : content.representative().name())
                .signatureImage(DrawnContractSignature.decode(request.signaturePng())).signedAt(now).confirmedAt(now)
                .acceptedTerms(ACCEPTED_TERMS).contentHash(version.getContentHash()).build());
        if (side == ContractSignerRole.OWNER) {
            contract.setStatus(ContractStatus.PENDING_MANAGER);
            notifications.notify(contract.getRepresentative(), "Hợp đồng chờ đại diện CLB ký",
                    "Chủ ngựa đã ký phiên bản " + version.getVersionNumber() + ".", managerLink(contract));
        } else {
            byte[] pdf = documents.signedPdf(id, version.getVersionNumber(), version.getContentHash(),
                    content, List.of(recorded.getFirst(), signature));
            version.setPdf(pdf);
            version.setPdfHash(ContractDocument.sha256(pdf));
            contract.setStatus(ContractStatus.SIGNED);
            contract.setSignedAt(now);
            notifications.notify(contract.getOwner(), "Hợp đồng đã ký đầy đủ", "Hai bên đã ký hợp đồng.",
                    ownerLink(contract));
            notifications.notify(contract.getRepresentative(), "Hợp đồng đã ký đầy đủ", "Hai bên đã ký hợp đồng.",
                    managerLink(contract));
        }
        audit.log(signer, "CONTRACT_SIGN", "contracts", id, "Ký phiên bản " + version.getVersionNumber() + ".");
        return view(contract, version);
    }

    @Transactional
    public View requestRevision(AuthUser actor, long id, ContractRequests.Revision request) {
        AdmissionContract contract = locked(id);
        ContractSignerRole side = signerRole(actor, contract);
        User requester = activeUser(actor, side == ContractSignerRole.OWNER ? RoleCode.HORSE_OWNER : RoleCode.CLUB_MANAGER);
        requireEligibleAdmission(contract.getAdmission());
        ContractVersion version = current(contract);
        requireStatus(contract, version, ContractStatus.PENDING_OWNER, ContractStatus.PENDING_MANAGER, ContractStatus.SIGNED);
        if (request.emergency() != null) {
            if (side != ContractSignerRole.OWNER) throw ApiException.forbidden("Chỉ chủ ngựa gửi đề xuất ủy quyền cấp cứu.");
            var proposal = request.emergency();
            checkEmergency(proposal.consent(), proposal.costLimit(), proposal.contactName(), proposal.contactPhone());
            contract.setRevisionProposalJson(documents.serialize(proposal));
        } else {
            contract.setRevisionProposalJson(null);
        }
        contract.setRevisionReason(request.reason().trim());
        contract.setStatus(ContractStatus.REVISION_REQUESTED);
        if (side == ContractSignerRole.OWNER) {
            notifications.notify(contract.getRepresentative(), "Chủ ngựa yêu cầu chỉnh sửa hợp đồng",
                    "Xem nội dung đề nghị chỉnh sửa trong hợp đồng.", managerLink(contract));
        } else {
            notifications.notify(contract.getOwner(), "Đại diện CLB yêu cầu chỉnh sửa hợp đồng",
                    "Xem nội dung đề nghị chỉnh sửa trong hợp đồng.", ownerLink(contract));
        }
        audit.log(requester, "CONTRACT_REQUEST_REVISION", "contracts", id, contract.getRevisionReason());
        return view(contract, version);
    }

    @Transactional
    public View cancel(AuthUser actor, long id, String reason) {
        User manager = activeUser(actor, RoleCode.CLUB_MANAGER);
        AdmissionContract contract = locked(id);
        ContractVersion version = current(contract);
        requireStatus(contract, version, ContractStatus.DRAFT, ContractStatus.PENDING_OWNER,
                ContractStatus.PENDING_MANAGER, ContractStatus.REVISION_REQUESTED);
        if (version.getPdfHash() != null) {
            throw ApiException.conflict("Phiên bản đã ký đầy đủ. Điều khoản chấm dứt cần được xử lý theo hợp đồng.");
        }
        contract.setStatus(ContractStatus.CANCELLED);
        contract.setRevisionReason(reason.trim());
        contract.setRevisionProposalJson(null);
        notifications.notify(contract.getOwner(), "Hợp đồng nhập chuồng đã hủy", reason.trim(), ownerLink(contract));
        audit.log(manager, "CONTRACT_CANCEL", "contracts", id, reason.trim());
        return view(contract, version);
    }

    @Transactional(readOnly = true)
    public Pdf pdf(AuthUser actor, long id, Integer versionNumber) {
        AdmissionContract contract = readable(actor, id);
        ContractVersion version = versionNumber == null ? current(contract) : version(contract, versionNumber);
        if (version.getPdf() == null || version.getPdfHash() == null) {
            throw ApiException.conflict("Phiên bản hợp đồng này chưa có PDF đã ký đầy đủ.");
        }
        byte[] content = version.getPdf();
        if (!ContractDocument.sha256(content).equals(version.getPdfHash())) {
            throw ApiException.conflict("Mã băm của PDF hợp đồng không khớp.");
        }
        return new Pdf(version.getVersionNumber(), version.getPdfHash(), content);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void requireFullySigned(HorseAdmission admission) {
        AdmissionContract contract = contracts.findLockedByAdmissionId(admission.getId())
                .orElseThrow(this::unsigned);
        ContractVersion version = current(contract);
        if (statusAt(contract, version, LocalDate.now(ZONE)) != ContractStatus.SIGNED
                || version.getPdfHash() == null || version.getPdf() == null
                || admission.getHorse().getOwner() == null
                || !admission.getHorse().getOwner().getId().equals(contract.getOwner().getId())) {
            throw unsigned();
        }
        List<ContractSignature> completed = signatures.findByVersion_IdOrderBySignedAtAscIdAsc(version.getId());
        if (completed.size() != 2 || completed.stream().noneMatch(s -> matches(s, contract, version, ContractSignerRole.OWNER))
                || completed.stream().noneMatch(s -> matches(s, contract, version, ContractSignerRole.CLUB_REPRESENTATIVE))) {
            throw unsigned();
        }
    }

    @Scheduled(cron = "0 5 0 * * *", zone = VIETNAM_ZONE)
    @Transactional
    public void expireContracts() {
        LocalDate today = LocalDate.now(ZONE);
        for (Long id : contracts.expiredCandidateIds(today, UNSIGNED, ContractStatus.SIGNED)) {
            AdmissionContract contract = locked(id);
            if (statusAt(contract, current(contract), today) == ContractStatus.EXPIRED) {
                contract.setStatus(ContractStatus.EXPIRED);
            }
        }
    }

    private Summary summary(AdmissionContract contract) {
        ContractVersion current = current(contract);
        var horse = contract.getAdmission().getHorse();
        return new Summary(contract.getId(), contract.getAdmission().getId(), horse.getId(), horse.getName(),
                statusAt(contract, current, LocalDate.now(ZONE)), current.getVersionNumber(),
                contract.getRepresentative().getId(), current.getTerms().signBy(), current.getTerms().endsOn(),
                contract.getSignedAt());
    }

    private View view(AdmissionContract contract, ContractVersion version) {
        var content = documents.frozenSnapshot(version.getSnapshotJson(), version.getContentHash());
        var recorded = signatures.findByVersion_IdOrderBySignedAtAscIdAsc(version.getId()).stream()
                .map(s -> new SignatureView(s.getSigner().getId(), s.getSignerRole(), s.getSignerName(), s.getSignedAt(),
                        s.getConfirmedAt(), s.getAcceptedTerms())).toList();
        var proposal = contract.getRevisionProposalJson() == null ? null
                : documents.deserialize(contract.getRevisionProposalJson(), ContractRequests.EmergencyProposal.class);
        return new View(contract.getId(), contract.getAdmission().getId(),
                statusAt(contract, version, LocalDate.now(ZONE)), contract.getOwner().getId(),
                contract.getRepresentative().getId(), new VersionView(version.getId(), version.getVersionNumber(),
                version.getContentHash(), version.getPdfHash(), content), recorded, contract.getRevisionReason(),
                proposal, contract.getSignedAt());
    }

    private ContractVersion saveVersion(AdmissionContract contract, ContractDocument.Snapshot content) {
        String json = documents.serialize(content);
        return versions.save(ContractVersion.builder().contract(contract).versionNumber(contract.getCurrentVersion())
                .terms(content.terms()).snapshotJson(json).contentHash(ContractDocument.sha256(json)).build());
    }

    private ContractDocument.Snapshot snapshot(AdmissionContract contract, User representative, ContractTerms terms) {
        User owner = contract.getOwner();
        var horse = contract.getAdmission().getHorse();
        if (horse.getOwner() == null || !horse.getOwner().getId().equals(owner.getId())) {
            throw ApiException.conflict("Chủ ngựa của hồ sơ đã thay đổi. Không thể sửa hợp đồng này.");
        }
        String address = profiles.findById(owner.getId()).map(profile -> profile.getAddress()).orElse(null);
        return new ContractDocument.Snapshot(terms,
                new ContractDocument.Party(representative.getId(), representative.getFullName(),
                        representative.getEmail(), representative.getPhone(), null),
                new ContractDocument.Party(owner.getId(), owner.getFullName(), owner.getEmail(), owner.getPhone(), address),
                new ContractDocument.HorseInfo(horse.getId(), horse.getCode(), horse.getName(), horse.getMicrochipId()));
    }

    private ContractTerms terms(ContractRequests.Terms input) {
        LocalDate today = LocalDate.now(ZONE);
        if (input.endsOn().isBefore(input.startsOn()) || input.endsOn().isBefore(today)) {
            throw ApiException.badRequest("Ngày kết thúc phải từ ngày bắt đầu trở đi và chưa qua.");
        }
        if (input.signBy() != null && (input.signBy().isBefore(today) || input.signBy().isAfter(input.endsOn()))) {
            throw ApiException.badRequest("Hạn ký phải từ hôm nay và không sau ngày kết thúc hợp đồng.");
        }
        boolean consent = input.emergencyConsent();
        checkEmergency(consent, input.emergencyCostLimit(), input.emergencyContactName(), input.emergencyContactPhone());
        return new ContractTerms(input.clubName().trim(), input.startsOn(), input.endsOn(), input.signBy(),
                input.careFee().setScale(2), input.trainingFee().setScale(2), input.veterinaryTerms().trim(),
                input.paymentTerms().trim(), input.clubResponsibilities().trim(), input.ownerResponsibilities().trim(),
                input.compensationTerms().trim(), consent,
                consent ? input.emergencyCostLimit().setScale(2) : null,
                consent ? input.emergencyContactName().trim() : null,
                consent ? input.emergencyContactPhone().trim() : null, input.terminationTerms().trim());
    }

    private void checkEmergency(boolean consent, BigDecimal limit, String name, String phone) {
        if (consent && (limit == null || name == null || name.isBlank() || phone == null || phone.isBlank())) {
            throw ApiException.badRequest("Ủy quyền cấp cứu cần hạn mức và thông tin người liên hệ.");
        }
    }

    private AdmissionContract readable(AuthUser actor, long id) {
        AdmissionContract contract = contracts.findById(id).orElseThrow(this::notFound);
        if (actor.role() == RoleCode.HORSE_OWNER) {
            requireOwner(contract, actor.id());
        } else {
            requireManager(actor);
        }
        return contract;
    }

    private void requireOwner(AdmissionContract contract, Long id) {
        User currentOwner = contract.getAdmission().getHorse().getOwner();
        if (!contract.getOwner().getId().equals(id) || currentOwner == null || !currentOwner.getId().equals(id)) {
            throw notFound();
        }
    }

    private void requireManager(AuthUser actor) {
        if (actor.role() != RoleCode.CLUB_MANAGER) throw ApiException.forbidden("Cần quyền quản lý hợp đồng.");
    }

    private User activeUser(AuthUser actor, RoleCode role) {
        if (actor.role() != role) throw ApiException.forbidden("Bạn không có quyền thực hiện thao tác này.");
        return users.findById(actor.id()).filter(user -> user.isActive() && user.getRole().getCode() == role)
                .orElseThrow(() -> ApiException.forbidden("Tài khoản không có quyền thực hiện thao tác này."));
    }

    private User representative(Long requested, User fallback) {
        Long id = requested == null ? fallback.getId() : requested;
        return users.findById(id).filter(user -> user.isActive() && user.getRole().getCode() == RoleCode.CLUB_MANAGER)
                .orElseThrow(() -> ApiException.badRequest("Đại diện CLB phải là quản lý đang hoạt động."));
    }

    private ContractSignerRole signerRole(AuthUser actor, AdmissionContract contract) {
        if (actor.role() == RoleCode.HORSE_OWNER) {
            requireOwner(contract, actor.id());
            return ContractSignerRole.OWNER;
        }
        requireManager(actor);
        if (!contract.getRepresentative().getId().equals(actor.id())) {
            throw ApiException.forbidden("Chỉ đại diện CLB được phân công mới được ký hoặc yêu cầu sửa.");
        }
        return ContractSignerRole.CLUB_REPRESENTATIVE;
    }

    private boolean matches(ContractSignature signature, AdmissionContract contract, ContractVersion version,
                            ContractSignerRole role) {
        Long signerId = role == ContractSignerRole.OWNER ? contract.getOwner().getId() : contract.getRepresentative().getId();
        return signature.getSignerRole() == role && signature.getSigner().getId().equals(signerId)
                && signature.getVersion().getId().equals(version.getId())
                && version.getContentHash().equals(signature.getContentHash())
                && signature.getSignedAt() != null && signature.getConfirmedAt() != null;
    }

    private AdmissionContract locked(long id) {
        return contracts.findLockedById(id).orElseThrow(this::notFound);
    }

    private ContractVersion current(AdmissionContract contract) {
        return version(contract, contract.getCurrentVersion());
    }

    private ContractVersion version(AdmissionContract contract, int number) {
        return versions.findByContract_IdAndVersionNumber(contract.getId(), number)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy phiên bản hợp đồng."));
    }

    private void requireStatus(AdmissionContract contract, ContractVersion version, ContractStatus... allowed) {
        if (!List.of(allowed).contains(statusAt(contract, version, LocalDate.now(ZONE)))) {
            throw ApiException.conflict("Trạng thái hiện tại của hợp đồng không cho phép thao tác này.");
        }
    }

    private ContractStatus statusAt(AdmissionContract contract, ContractVersion version, LocalDate date) {
        var status = contract.getStatus();
        var terms = version.getTerms();
        if (UNSIGNED.contains(status) && (terms.endsOn().isBefore(date)
                || (terms.signBy() != null && terms.signBy().isBefore(date)))) return ContractStatus.EXPIRED;
        if (status == ContractStatus.SIGNED && terms.endsOn().isBefore(date)) return ContractStatus.EXPIRED;
        return status;
    }

    private void requireEligibleAdmission(HorseAdmission admission) {
        if (admission.getHorse().isDeleted() || !CONTRACT_ADMISSIONS.contains(admission.getStatus())) {
            throw ApiException.conflict("Hồ sơ nhập chuồng hiện không thể xử lý hợp đồng.");
        }
    }

    private ApiException notFound() {
        return ApiException.notFound("Không tìm thấy hợp đồng.");
    }

    private ApiException unsigned() {
        return ApiException.conflict("Cần hợp đồng còn hiệu lực và có chữ ký của cả hai bên trên cùng phiên bản trước khi nhận ngựa.");
    }

    private String ownerLink(AdmissionContract contract) {
        return "/owner/contracts/" + contract.getId();
    }

    private String managerLink(AdmissionContract contract) {
        return "/manager/contracts/" + contract.getId();
    }
}
