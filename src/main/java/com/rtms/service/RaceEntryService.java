package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.OwnerDecisionRequest;
import com.rtms.dto.request.RaceResultRequest;
import com.rtms.dto.request.RegisterRaceEntryRequest;
import com.rtms.dto.response.RaceEligibilityResponse;
import com.rtms.dto.response.RaceEntryResponse;
import com.rtms.dto.response.RaceHistoryResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.PreviousRaceRecord;
import com.rtms.entity.Race;
import com.rtms.entity.RaceEntry;
import com.rtms.entity.User;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.repository.PreviousRaceRecordRepository;
import com.rtms.repository.RaceEntryRepository;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.UserRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Flow 05: HLV đăng ký ngựa đủ điều kiện, chủ ngựa duyệt trong 48 giờ, CM nhập kết quả (BR-29, BR-30, BR-50).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RaceEntryService {

    static final String COST_SOURCE = "RACE_ENTRY";
    private static final String LINK = "/race-entries/";

    private final RaceEntryRepository raceEntryRepository;
    private final PreviousRaceRecordRepository previousRaceRecordRepository;
    private final UserRepository userRepository;
    private final RaceService raceService;
    private final HorseService horseService;
    private final HorseRepository horses;
    private final CostEntryService costEntryService;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;
    private final RaceSettings settings;
    private final OverdueInvoiceCheck overdueInvoiceCheck;
    private final PackageSettings packageSettings;

    // ---------- Kiểm tra điều kiện và đăng ký ----------

    /** HLV xem trước ngựa có đăng ký được giải không, kèm mọi lý do. */
    @Transactional(readOnly = true)
    public RaceEligibilityResponse eligibility(Long raceId, Long horseId) {
        Race race = raceService.getRace(raceId);
        Horse horse = horseService.getById(horseId);
        List<String> reasons = reasons(race, horse, LocalDateTime.now(), true, null);
        return new RaceEligibilityResponse(race.getId(), horse.getId(), horse.getName(), reasons.isEmpty(), reasons);
    }

    @Transactional
    public RaceEntryResponse register(RegisterRaceEntryRequest req, AuthUser user) {
        Horse horse = horses.findForUpdate(req.horseId()).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        Race race = raceService.getRaceForUpdate(req.raceId());
        if (horse.getTrainer() == null) {
            throw ApiException.conflict("Ngựa chưa được phân công HLV phụ trách để đăng ký giải.");
        }
        if (!horse.getTrainer().getId().equals(user.id())) {
            throw ApiException.forbidden("Chỉ HLV phụ trách ngựa " + horse.getName() + " ("
                    + horse.getTrainer().getFullName() + ") được đăng ký ngựa này.");
        }
        LocalDateTime now = LocalDateTime.now();
        List<String> reasons = reasons(race, horse, now, true, null);
        if (!reasons.isEmpty()) {
            throw ApiException.badRequest("Ngựa " + horse.getName() + " chưa đăng ký được: " + String.join(" ", reasons));
        }
        RaceEntry entry = raceEntryRepository.save(RaceEntry.builder().race(race).horse(horse)
                .registeredBy(userRepository.getReferenceById(user.id())).registeredAt(now)
                .status(RaceEntryStatus.WAITING_OWNER).build());
        LocalDateTime approveBy = approveBy(entry);
        notificationService.notify(horse.getOwner(), "Ngựa " + horse.getName() + " được đăng ký giải " + race.getName(),
                "Giải " + race.getName() + " ngày " + CareAccess.dateTime(race.getRaceDate()) + " tại " + race.getLocation()
                        + ", lệ phí " + CareAccess.money(race.getEntryFee()) + ". Vui lòng duyệt hoặc từ chối trước "
                        + CareAccess.dateTime(approveBy) + ", quá hạn lượt đăng ký sẽ tự huỷ.", LINK + entry.getId());
        return RaceEntryResponse.from(entry, approveBy);
    }

    /**
     * Mọi lý do ngựa không vào được giải. checkDeadline = false khi chủ duyệt (hạn duyệt đã tính theo hạn đăng ký).
     * Hạng của giải chưa kiểm tra vì ngựa chưa có hạng trong ERD.
     */
    private List<String> reasons(Race race, Horse horse, LocalDateTime now, boolean checkDeadline, Long ignoreEntryId) {
        List<String> reasons = new ArrayList<>();
        if (horse.getLifeStatus() != LifeStatus.ACTIVE) {
            reasons.add("Ngựa không ở trung tâm (" + horse.getLifeStatus().label() + ").");
        }
        if (horse.getOwner() == null) reasons.add("Ngựa chưa có chủ.");
        if (horse.getHealthStatus() != HealthStatus.ELIGIBLE) {
            reasons.add(horse.getHealthStatus() == null ? "Ngựa chưa có kết quả khám sức khoẻ."
                    : "Tình trạng sức khoẻ là " + horse.getHealthStatus().label() + ", cần Đủ điều kiện.");
        }
        if (horse.isTrainingLocked()) reasons.add("Ngựa đang bị khoá tập.");
        if (horse.effectivePackage() == ServicePackage.BASIC && race.getRaceDate() != null) {
            // Gói cơ bản: tối đa N giải trong tháng có ngày đua (gói nâng cao không giới hạn).
            int max = packageSettings.basicMaxRacesPerMonth();
            java.time.YearMonth month = java.time.YearMonth.from(race.getRaceDate());
            long taken = raceEntryRepository.countOfHorseBetween(horse.getId(),
                    java.util.EnumSet.of(RaceEntryStatus.WAITING_OWNER, RaceEntryStatus.CONFIRMED),
                    month.atDay(1).atStartOfDay(), month.plusMonths(1).atDay(1).atStartOfDay(), ignoreEntryId);
            if (taken >= max) {
                reasons.add("Gói cơ bản tối đa " + max + " giải mỗi tháng; ngựa đã có " + taken + " giải trong tháng "
                        + month.getMonthValue() + "/" + month.getYear() + ". Nâng lên gói nâng cao để đăng ký thêm.");
            }
        }
        if (race.getMinAge() != null || race.getMaxAge() != null) {
            if (horse.getBirthDate() == null) {
                reasons.add("Ngựa chưa có ngày sinh để kiểm tra tuổi.");
            } else {
                int age = Period.between(horse.getBirthDate(), race.getRaceDate().toLocalDate()).getYears();
                if (race.getMinAge() != null && age < race.getMinAge()) {
                    reasons.add("Ngựa " + age + " tuổi vào ngày đua, giải yêu cầu từ " + race.getMinAge() + " tuổi.");
                }
                if (race.getMaxAge() != null && age > race.getMaxAge()) {
                    reasons.add("Ngựa " + age + " tuổi vào ngày đua, giải chỉ nhận đến " + race.getMaxAge() + " tuổi.");
                }
            }
        }
        if (checkDeadline && !now.isBefore(race.getRegistrationDeadline())) {
            reasons.add("Đã hết hạn đăng ký (" + CareAccess.dateTime(race.getRegistrationDeadline()) + ").");
        }
        if (ignoreEntryId == null && raceEntryRepository.existsByRace_IdAndHorse_IdAndStatusIn(
                race.getId(), horse.getId(), RaceService.ACTIVE)) {
            reasons.add("Ngựa đã có lượt đăng ký giải này.");
        }
        if (horse.getOwner() != null
                && overdueInvoiceCheck.blocksNewRaceEntries(horse.getOwner().getId(), settings.blockAfterOverdueDays())) {
            reasons.add("Chủ ngựa có hoá đơn quá hạn trên " + settings.blockAfterOverdueDays()
                    + " ngày, cần thanh toán trước khi đăng ký đua.");
        }
        return reasons;
    }

    // ---------- Chủ ngựa duyệt / từ chối ----------

    @Transactional
    public RaceEntryResponse approve(Long id, OwnerDecisionRequest req, AuthUser user) {
        RaceEntry entry = getWaitingOfOwner(id, user);
        LocalDateTime now = LocalDateTime.now();
        List<String> reasons = reasons(entry.getRace(), entry.getHorse(), now, false, entry.getId());
        if (!reasons.isEmpty()) {
            throw ApiException.badRequest("Không duyệt được vì ngựa không còn đủ điều kiện: " + String.join(" ", reasons));
        }
        entry.setStatus(RaceEntryStatus.CONFIRMED);
        entry.setOwnerDecidedAt(now);
        entry.setOwnerNote(note(req));
        Race race = entry.getRace();
        costEntryService.record(entry.getHorse(), CostCategory.ENTRY, race.getEntryFee(), COST_SOURCE, entry.getId(),
                "Lệ phí giải " + race.getName() + " (" + CareAccess.date(race.getRaceDate().toLocalDate()) + ")",
                now.toLocalDate());
        String title = "Chủ ngựa đã duyệt: " + entry.getHorse().getName() + " - " + race.getName();
        notificationService.notify(entry.getRegisteredBy(), title,
                "Lượt đăng ký đã được xác nhận và gửi cho đơn vị tổ chức.", LINK + id);
        notificationService.notifyRole(RoleCode.CLUB_MANAGER, title,
                "Lượt đăng ký đã xác nhận, cần gửi cho đơn vị tổ chức giải " + race.getName() + ".", LINK + id);
        return RaceEntryResponse.from(entry, null);
    }

    @Transactional
    public RaceEntryResponse decline(Long id, OwnerDecisionRequest req, AuthUser user) {
        RaceEntry entry = getWaitingOfOwner(id, user);
        entry.setStatus(RaceEntryStatus.DECLINED);
        entry.setOwnerDecidedAt(LocalDateTime.now());
        entry.setOwnerNote(note(req));
        notificationService.notify(entry.getRegisteredBy(),
                "Chủ ngựa từ chối: " + entry.getHorse().getName() + " - " + entry.getRace().getName(),
                entry.getOwnerNote() == null ? "Chủ ngựa không đồng ý cho ngựa tham gia giải này."
                        : "Ghi chú của chủ ngựa: " + entry.getOwnerNote(), LINK + id);
        return RaceEntryResponse.from(entry, null);
    }

    private RaceEntry getWaitingOfOwner(Long id, AuthUser user) {
        RaceEntry entry = raceEntryRepository.lockById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy lượt đăng ký."));
        User owner = entry.getHorse().getOwner();
        if (owner == null || !owner.getId().equals(user.id())) {
            throw ApiException.forbidden("Bạn chỉ duyệt được lượt đăng ký của ngựa mình.");
        }
        if (entry.getStatus() != RaceEntryStatus.WAITING_OWNER) {
            throw ApiException.conflict("Lượt đăng ký này không còn chờ duyệt (" + entry.getStatus().getDisplayName() + ").");
        }
        if (!LocalDateTime.now().isBefore(approveBy(entry))) {
            throw ApiException.conflict("Đã quá hạn duyệt (" + CareAccess.dateTime(approveBy(entry))
                    + "), lượt đăng ký sẽ tự huỷ.");
        }
        return entry;
    }

    private static String note(OwnerDecisionRequest req) {
        return req == null || CareAccess.isBlank(req.note()) ? null : req.note().trim();
    }

    /** Hạn duyệt: sớm hơn giữa 48 giờ sau khi đăng ký và hạn đăng ký của giải. */
    private LocalDateTime approveBy(RaceEntry e) {
        LocalDateTime byHours = e.getRegisteredAt().plusHours(settings.ownerApprovalHours());
        LocalDateTime deadline = e.getRace().getRegistrationDeadline();
        return byHours.isBefore(deadline) ? byHours : deadline;
    }

    // ---------- Huỷ ----------

    /** HLV (người đăng ký hoặc HLV phụ trách) hoặc CM huỷ lượt chưa đua, bắt buộc có lý do. */
    @Transactional
    public RaceEntryResponse cancel(Long id, String reason, AuthUser user) {
        RaceEntry entry = getEntry(id);
        if (user.role() == RoleCode.HEAD_TRAINER) {
            Horse horse = entry.getHorse();
            boolean mine = entry.getRegisteredBy().getId().equals(user.id())
                    || (horse.getTrainer() != null && horse.getTrainer().getId().equals(user.id()));
            if (!mine) throw ApiException.forbidden("Bạn chỉ huỷ được lượt đăng ký của ngựa mình phụ trách.");
        }
        if (!RaceService.ACTIVE.contains(entry.getStatus())) {
            throw ApiException.conflict("Lượt đăng ký đang ở trạng thái " + entry.getStatus().getDisplayName() + ", không huỷ được.");
        }
        if (!LocalDateTime.now().isBefore(entry.getRace().getRaceDate())) {
            throw ApiException.conflict("Giải đã diễn ra, không huỷ được.");
        }
        doCancel(entry, reason.trim(), user.role() == RoleCode.CLUB_MANAGER);
        return RaceEntryResponse.from(entry, null);
    }

    /** Gọi trong cùng giao dịch lưu kết quả khám, sau khi cập nhật ngựa. */
    @Transactional
    public void cancelForMedicalRestriction(Horse horse) {
        if (horse.isTrainingLocked()) {
            cancelForHorse(horse, "Ngựa bị khóa huấn luyện.");
        } else if (horse.getHealthStatus() == HealthStatus.INJURED || horse.getHealthStatus() == HealthStatus.QUARANTINE) {
            cancelForHorse(horse, "Tình trạng sức khỏe của ngựa: " + horse.getHealthStatus().label() + ".");
        }
    }

    /** Ngựa bị khoá tập, chấn thương, cách ly hoặc rời trung tâm: huỷ mọi lượt chưa đua (gọi từ Flow 03 / rời trung tâm). */
    @Transactional
    public int cancelForHorse(Horse horse, String reason) {
        List<RaceEntry> entries = raceEntryRepository.findUpcomingOfHorse(horse.getId(), RaceService.ACTIVE,
                LocalDateTime.now());
        entries.forEach(e -> doCancel(e, reason, true));
        return entries.size();
    }

    private void doCancel(RaceEntry entry, String reason, boolean notifyTrainer) {
        entry.setStatus(RaceEntryStatus.CANCELED);
        entry.setCanceledAt(LocalDateTime.now());
        entry.setCancelReason(reason);
        costEntryService.removeUnbilled(COST_SOURCE, entry.getId());
        String title = "Huỷ đăng ký: " + entry.getHorse().getName() + " - " + entry.getRace().getName();
        String content = "Lý do: " + reason;
        if (entry.getHorse().getOwner() != null) {
            notificationService.notify(entry.getHorse().getOwner(), title, content, LINK + entry.getId());
        }
        if (notifyTrainer) notificationService.notify(entry.getRegisteredBy(), title, content, LINK + entry.getId());
    }

    /** Job: lượt chờ chủ ngựa quá hạn thì tự huỷ (BR-29). */
    @Transactional
    public int expireWaiting(LocalDateTime now) {
        int hours = settings.ownerApprovalHours();
        List<RaceEntry> expired = raceEntryRepository.findWaitingExpired(now.minusHours(hours), now);
        for (RaceEntry e : expired) {
            String reason = e.getRace().getRegistrationDeadline().isAfter(now)
                    ? "Chủ ngựa không duyệt trong " + hours + " giờ."
                    : "Đã hết hạn đăng ký của giải mà chủ ngựa chưa duyệt.";
            doCancel(e, reason, true);
        }
        if (!expired.isEmpty()) log.info("Auto-canceled {} race entries waiting for owner", expired.size());
        return expired.size();
    }

    // ---------- Kết quả ----------

    @Transactional
    public RaceEntryResponse enterResult(Long id, RaceResultRequest req, AuthUser user) {
        RaceEntry entry = getEntry(id);
        if (entry.getStatus() != RaceEntryStatus.CONFIRMED) {
            throw ApiException.conflict("Chỉ nhập kết quả cho lượt đăng ký đã xác nhận.");
        }
        if (LocalDateTime.now().isBefore(entry.getRace().getRaceDate())) {
            throw ApiException.conflict("Giải chưa diễn ra (" + CareAccess.dateTime(entry.getRace().getRaceDate()) + ").");
        }
        if (!req.notFinished()) {
            if (req.finishPosition() == null) throw ApiException.badRequest("Vui lòng nhập hạng về đích.");
            if (raceEntryRepository.existsByRace_IdAndFinishPositionAndIdNot(entry.getRace().getId(),
                    req.finishPosition(), entry.getId())) {
                throw ApiException.conflict("Hạng " + req.finishPosition() + " đã có ngựa khác của trung tâm trong giải này.");
            }
        }
        boolean editing = entry.hasResult();
        String before = editing ? describe(entry) : null;
        entry.setNotFinished(req.notFinished());
        entry.setFinishPosition(req.notFinished() ? null : req.finishPosition());
        entry.setFinishTime(req.notFinished() || CareAccess.isBlank(req.finishTime()) ? null : req.finishTime().trim());
        entry.setPrizeAmount(req.prizeAmount() == null ? BigDecimal.ZERO : req.prizeAmount());
        User actor = userRepository.getReferenceById(user.id());
        entry.setResultEnteredBy(actor);
        entry.setResultEnteredAt(LocalDateTime.now());
        if (editing) {
            auditLogService.log(actor, "RACE_RESULT_UPDATE", "race_entries", entry.getId(),
                    before + " -> " + describe(entry));
        }
        if (entry.getHorse().getOwner() != null) {
            notificationService.notify(entry.getHorse().getOwner(),
                    (editing ? "Kết quả được cập nhật: " : "Kết quả giải ") + entry.getRace().getName(),
                    "Ngựa " + entry.getHorse().getName() + ": " + describe(entry) + ".", LINK + entry.getId());
        }
        return RaceEntryResponse.from(entry, null);
    }

    private static String describe(RaceEntry e) {
        String place = e.isNotFinished() ? "không về đích" : "hạng " + e.getFinishPosition()
                + (e.getFinishTime() == null ? "" : ", thời gian " + e.getFinishTime());
        return place + ", tiền thưởng " + CareAccess.money(e.getPrizeAmount());
    }

    // ---------- Xem ----------

    @Transactional(readOnly = true)
    public RaceEntryResponse get(Long id, AuthUser user) {
        RaceEntry entry = getEntry(id);
        CareAccess.checkCanViewHorse(entry.getHorse(), user);
        return RaceEntryResponse.from(entry, approveBy(entry));
    }

    /** Danh sách lượt đăng ký; chủ ngựa chỉ thấy ngựa của mình. */
    @Transactional(readOnly = true)
    public PageResponse<RaceEntryResponse> search(Long raceId, Long horseId, RaceEntryStatus status, int page, int size,
                                                  AuthUser user) {
        Long ownerId = user.role() == RoleCode.HORSE_OWNER ? user.id() : null;
        return PageResponse.of(raceEntryRepository.search(raceId, horseId, ownerId, status,
                PageRequest.of(page, Math.min(size, 100))), e -> RaceEntryResponse.from(e, approveBy(e)));
    }

    /** Lịch sử thành tích: giải trước khi về trung tâm và kết quả ở trung tâm, mới nhất trước. */
    @Transactional(readOnly = true)
    public RaceHistoryResponse history(Long horseId, AuthUser user) {
        Horse horse = horseService.getById(horseId);
        CareAccess.checkCanViewHorse(horse, user);
        List<RaceHistoryResponse.Item> items = new ArrayList<>();
        for (PreviousRaceRecord p : previousRaceRecordRepository.findByHorse_IdOrderByRaceDateDesc(horseId)) {
            items.add(new RaceHistoryResponse.Item("PREVIOUS", null, p.getRaceName(), p.getRaceDate(), p.getRacecourse(),
                    p.getDistanceM(), p.getFinishPosition(), null, p.getPrizeAmount(), false));
        }
        for (RaceEntry e : raceEntryRepository.findResultsOfHorse(horseId)) {
            Race r = e.getRace();
            items.add(new RaceHistoryResponse.Item("CENTER", e.getId(), r.getName(), r.getRaceDate().toLocalDate(),
                    r.getLocation(), r.getDistanceM(), e.getFinishPosition(), e.getFinishTime(), e.getPrizeAmount(),
                    e.isNotFinished()));
        }
        items.sort(Comparator.comparing(RaceHistoryResponse.Item::raceDate).reversed());
        BigDecimal total = items.stream().map(i -> i.prizeAmount() == null ? BigDecimal.ZERO : i.prizeAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        int wins = (int) items.stream().filter(i -> Integer.valueOf(1).equals(i.finishPosition())).count();
        return new RaceHistoryResponse(horse.getId(), horse.getName(), items.size(), wins, total, items);
    }

    private RaceEntry getEntry(Long id) {
        return raceEntryRepository.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy lượt đăng ký."));
    }
}
