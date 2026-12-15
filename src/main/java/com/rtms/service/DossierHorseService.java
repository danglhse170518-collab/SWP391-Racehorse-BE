package com.rtms.service;

import com.rtms.dto.request.DossierRequest;
import com.rtms.dto.request.ParentRequest;
import com.rtms.entity.Horse;
import com.rtms.entity.User;
import com.rtms.entity.enums.HorseSex;
import com.rtms.entity.enums.HorseRegistrationStatus;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.PreviousRaceRecordRepository;
import com.rtms.dto.request.PreviousRaceRequest;
import com.rtms.entity.PreviousRaceRecord;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/** Hồ sơ ngựa và phả hệ (BR-06, BR-07). */
@Service
@RequiredArgsConstructor
public class DossierHorseService {

    private final HorseRepository horseRepository;
    private final PreviousRaceRecordRepository previousRaceRepository;

    @Transactional(readOnly = true)
    public Horse getById(Long id) {
        return horseRepository.findById(id).filter(h -> !h.isDeleted()).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
    }

    /** Tạo ngựa chờ nhập chuồng từ hồ sơ của chủ ngựa. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Horse createPending(User owner, DossierRequest req) {
        String chip = req.microchipId();
        if (chip != null && horseRepository.existsByMicrochipId(chip)) {
            throw ApiException.conflict("Số microchip " + chip + " đã có trong hệ thống.");
        }
        Horse horse = Horse.builder()
                .owner(owner)
                .lifeStatus(LifeStatus.PENDING_ADMISSION)
                .registrationStatus(HorseRegistrationStatus.DRAFT)
                .servicePackage(req.servicePackage() == null ? com.rtms.entity.enums.ServicePackage.BASIC : req.servicePackage())
                .build();
        applyProfile(horse, req);
        horse = horseRepository.save(horse);
        horse.setCode(String.format("HR-%04d", horse.getId()));
        // Bố mẹ gán sau khi ngựa có id để kiểm tra vòng lặp phả hệ.
        horse.setSire(resolveParent(req.sire(), HorseSex.MALE, horse));
        horse.setDam(resolveParent(req.dam(), HorseSex.FEMALE, horse));
        replacePreviousRaces(horse, req.previousRaces());
        return horse;
    }

    /** Sửa thông tin ngựa khi hồ sơ còn Draft/Returned. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void updatePending(Horse horse, DossierRequest req) {
        String chip = req.microchipId();
        if (chip != null && horseRepository.existsByMicrochipIdAndIdNot(chip, horse.getId())) {
            throw ApiException.conflict("Số microchip " + chip + " đã có trong hệ thống.");
        }
        applyProfile(horse, req);
        horse.setSire(resolveParent(req.sire(), HorseSex.MALE, horse));
        horse.setDam(resolveParent(req.dam(), HorseSex.FEMALE, horse));
        replacePreviousRaces(horse, req.previousRaces());
    }

    /** BR-53: các cuộc đua ngựa đã chạy trước khi vào trung tâm; null = giữ nguyên. */
    private void replacePreviousRaces(Horse horse, java.util.List<PreviousRaceRequest> races) {
        if (races == null) return;
        previousRaceRepository.deleteByHorse_Id(horse.getId());
        for (PreviousRaceRequest r : races) {
            previousRaceRepository.save(PreviousRaceRecord.builder().horse(horse).raceName(r.raceName().trim())
                    .raceDate(r.raceDate()).racecourse(trimToNull(r.racecourse())).distanceM(r.distanceM())
                    .finishPosition(r.finishPosition()).prizeAmount(r.prizeAmount()).build());
        }
    }

    private void applyProfile(Horse horse, DossierRequest req) {
        if (req.birthDate() != null && req.birthDate().isAfter(LocalDate.now())) {
            throw ApiException.badRequest("Ngày sinh không được ở tương lai.");
        }
        horse.setName(req.name().trim());
        horse.setBirthDate(req.birthDate());
        horse.setSex(req.sex());
        horse.setColor(trimToNull(req.color()));
        horse.setMicrochipId(req.microchipId());
        horse.setRegistrationNo(req.registrationNo());
        horse.setBreed(req.breed());
        if (req.servicePackage() != null) horse.setServicePackage(req.servicePackage());
        horse.setDeclaredMedicalHistory(trimToNull(req.declaredMedicalHistory()));
    }

    /**
     * Ngựa bố/mẹ: chọn ngựa có sẵn (horseId) hoặc nhập tên + số đăng ký của ngựa ngoài (lưu thành ngựa External).
     * Bố phải là ngựa đực, mẹ là ngựa cái, và ngựa không được là tổ tiên của chính nó.
     */
    private Horse resolveParent(ParentRequest p, HorseSex requiredSex, Horse child) {
        if (p == null || (p.horseId() == null && isBlank(p.name()))) {
            return null;
        }
        String label = requiredSex == HorseSex.MALE ? "Ngựa bố" : "Ngựa mẹ";
        Horse parent;
        if (p.horseId() != null) {
            parent = horseRepository.findById(p.horseId()).filter(h -> !h.isDeleted())
                    .orElseThrow(() -> ApiException.badRequest(label + " không tồn tại trong hệ thống."));
            if (parent.getSex() != requiredSex) {
                throw ApiException.badRequest(label + (requiredSex == HorseSex.MALE
                        ? " phải là ngựa đực." : " phải là ngựa cái."));
            }
            if (isSelfOrDescendant(parent, child)) {
                throw ApiException.badRequest("Ngựa không thể là tổ tiên của chính nó.");
            }
        } else {
            String regNo = trimToNull(p.registrationNo());
            String name = p.name().trim();
            parent = requiredSex == HorseSex.MALE ? child.getSire() : child.getDam();
            // Số trên giấy có thể trùng giữa các đơn vị cấp. Chỉ dùng lại bố/mẹ đã gắn với hồ sơ này.
            if (parent == null || parent.isDeleted() || !parent.isExternal()
                    || !name.equals(parent.getName()) || !Objects.equals(regNo, parent.getRegistrationNo())) {
                parent = horseRepository.save(Horse.builder()
                        .name(name)
                        .registrationNo(regNo)
                        .sex(requiredSex)
                        .external(true)
                        .lifeStatus(LifeStatus.EXTERNAL)
                        .build());
                parent.setCode(String.format("HR-%04d", parent.getId()));
            } else if (parent.getSex() != requiredSex) {
                throw ApiException.badRequest(label + (requiredSex == HorseSex.MALE
                        ? " phải là ngựa đực." : " phải là ngựa cái."));
            }
        }
        return parent;
    }

    /** true nếu candidate chính là child hoặc có child trong tổ tiên của nó. */
    private boolean isSelfOrDescendant(Horse candidate, Horse child) {
        if (child.getId() == null) return false;
        Deque<Horse> queue = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        queue.add(candidate);
        while (!queue.isEmpty()) {
            Horse h = queue.poll();
            if (h == null || !seen.add(h.getId())) continue;
            if (h.getId().equals(child.getId())) return true;
            if (h.getSire() != null) queue.add(h.getSire());
            if (h.getDam() != null) queue.add(h.getDam());
        }
        return false;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String trimToNull(String s) {
        return isBlank(s) ? null : s.trim();
    }
}
