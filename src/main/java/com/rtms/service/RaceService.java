package com.rtms.service;

import com.rtms.dto.request.SaveRaceRequest;
import com.rtms.dto.response.RaceResponse;
import com.rtms.entity.Race;
import com.rtms.entity.RaceEntry;
import com.rtms.entity.enums.RaceEntryStatus;
import com.rtms.exception.ApiException;
import com.rtms.repository.RaceEntryRepository;
import com.rtms.repository.RaceRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Club Manager quản lý giải đua (UC Manage race events). */
@Service
@RequiredArgsConstructor
public class RaceService {

    static final List<RaceEntryStatus> ACTIVE = List.of(RaceEntryStatus.WAITING_OWNER, RaceEntryStatus.CONFIRMED);
    private static final String LINK = "/races/";

    private final RaceRepository raceRepository;
    private final RaceEntryRepository raceEntryRepository;
    private final NotificationService notificationService;

    @Transactional
    public RaceResponse create(SaveRaceRequest req) {
        validate(req);
        if (!req.raceDate().isAfter(LocalDateTime.now())) {
            throw ApiException.badRequest("Ngày giờ đua phải ở tương lai.");
        }
        Race race = new Race();
        apply(race, req);
        return RaceResponse.from(raceRepository.save(race));
    }

    @Transactional
    public RaceResponse update(Long id, SaveRaceRequest req) {
        Race race = getRace(id);
        if (!race.getRaceDate().isAfter(LocalDateTime.now())) {
            throw ApiException.conflict("Giải đã diễn ra, không sửa được.");
        }
        validate(req);
        if (race.getEntryFee().compareTo(req.entryFee()) != 0
                && raceEntryRepository.existsByRace_IdAndStatus(id, RaceEntryStatus.CONFIRMED)) {
            throw ApiException.conflict("Giải đã có ngựa được chủ xác nhận nên không đổi lệ phí được.");
        }
        List<String> changes = changes(race, req);
        apply(race, req);
        if (!changes.isEmpty()) {
            List<RaceEntry> entries = raceEntryRepository.findOfRace(id, ACTIVE);
            String content = "Giải " + race.getName() + " vừa thay đổi: " + String.join("; ", changes)
                    + ". Vui lòng kiểm tra lại lượt đăng ký.";
            for (RaceEntry e : entries) {
                if (e.getHorse().getOwner() != null) {
                    notificationService.notify(e.getHorse().getOwner(), "Giải đua thay đổi", content, LINK + id);
                }
                notificationService.notify(e.getRegisteredBy(), "Giải đua thay đổi", content, LINK + id);
            }
        }
        return RaceResponse.from(race);
    }

    @Transactional
    public void delete(Long id) {
        Race race = getRace(id);
        if (raceEntryRepository.existsByRace_Id(id)) {
            throw ApiException.conflict("Giải " + race.getName() + " đã có lượt đăng ký nên không xoá được.");
        }
        raceRepository.delete(race);
    }

    @Transactional(readOnly = true)
    public RaceResponse get(Long id) {
        return RaceResponse.from(getRace(id));
    }

    /** Lịch giải: mặc định các giải từ hôm nay trở đi. */
    @Transactional(readOnly = true)
    public PageResponse<RaceResponse> search(LocalDate from, LocalDate to, boolean includePast, int page, int size) {
        LocalDateTime fromTime = from != null ? from.atStartOfDay() : includePast ? null : LocalDate.now().atStartOfDay();
        LocalDateTime toTime = to == null ? null : to.plusDays(1).atStartOfDay();
        return PageResponse.of(raceRepository.search(fromTime, toTime, PageRequest.of(page, Math.min(size, 100))),
                RaceResponse::from);
    }

    Race getRace(Long id) {
        return raceRepository.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy giải đua."));
    }

    Race getRaceForUpdate(Long id) {
        return raceRepository.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy giải đua."));
    }

    private static void validate(SaveRaceRequest req) {
        if (!req.registrationDeadline().isBefore(req.raceDate())) {
            throw ApiException.badRequest("Hạn đăng ký phải trước ngày giờ đua.");
        }
        if (req.minAge() != null && req.maxAge() != null && req.maxAge() < req.minAge()) {
            throw ApiException.badRequest("Tuổi tối đa phải lớn hơn hoặc bằng tuổi tối thiểu.");
        }
    }

    private static void apply(Race race, SaveRaceRequest req) {
        race.setName(req.name().trim());
        race.setOrganizer(CareAccess.isBlank(req.organizer()) ? null : req.organizer().trim());
        race.setRaceDate(req.raceDate());
        race.setLocation(req.location().trim());
        race.setDistanceM(req.distanceM());
        race.setSurface(req.surface());
        race.setRaceClass(CareAccess.isBlank(req.raceClass()) ? null : req.raceClass().trim());
        race.setMinAge(req.minAge());
        race.setMaxAge(req.maxAge());
        race.setEntryFee(req.entryFee());
        race.setRegistrationDeadline(req.registrationDeadline());
    }

    private static List<String> changes(Race race, SaveRaceRequest req) {
        List<String> list = new ArrayList<>();
        if (!race.getRaceDate().equals(req.raceDate())) {
            list.add("ngày đua " + CareAccess.dateTime(race.getRaceDate()) + " → " + CareAccess.dateTime(req.raceDate()));
        }
        if (!race.getLocation().equals(req.location().trim())) list.add("địa điểm " + req.location().trim());
        if (!race.getRegistrationDeadline().equals(req.registrationDeadline())) {
            list.add("hạn đăng ký " + CareAccess.dateTime(req.registrationDeadline()));
        }
        if (race.getEntryFee().compareTo(req.entryFee()) != 0) list.add("lệ phí " + CareAccess.money(req.entryFee()));
        if (!Objects.equals(race.getMinAge(), req.minAge()) || !Objects.equals(race.getMaxAge(), req.maxAge())) {
            list.add("điều kiện tuổi");
        }
        if (!race.getDistanceM().equals(req.distanceM()) || race.getSurface() != req.surface()) {
            list.add("cự ly/mặt đường");
        }
        return list;
    }
}
