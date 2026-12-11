package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.TreatmentExamRequest;
import com.rtms.dto.response.TreatmentExamResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.MedicalRecord;
import com.rtms.entity.enums.ExamType;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.MedicalRecordRepository;
import com.rtms.repository.UserRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class HorseTreatmentService {
    private static final Set<HealthStatus> FOLLOW_UP_STATUSES =
            Set.of(HealthStatus.MONITORING, HealthStatus.INJURED, HealthStatus.QUARANTINE);

    private final HorseRepository horses;
    private final MedicalRecordRepository exams;
    private final UserRepository users;
    private final AuditLogService audit;

    public record TreatmentHorse(Long id, String code, String name, HealthStatus healthStatus) {}

    @Transactional(readOnly = true)
    public PageResponse<TreatmentHorse> queue(int page, int size) {
        return PageResponse.of(horses.findTreatmentQueue(FOLLOW_UP_STATUSES, pageRequest(page, size)),
                horse -> new TreatmentHorse(horse.getId(), horse.getCode(), horse.getName(), horse.getHealthStatus()));
    }

    @Transactional(readOnly = true)
    public PageResponse<TreatmentExamResponse> history(Long id, int page, int size) {
        horses.findById(id).filter(horse -> !horse.isDeleted())
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        return PageResponse.of(exams.findByHorse_IdAndExamTypeOrderByExamDateDescIdDesc(
                id, ExamType.FOLLOW_UP, pageRequest(page, size)), TreatmentExamResponse::from);
    }

    @Transactional
    public TreatmentExamResponse record(Long id, AuthUser me, TreatmentExamRequest request) {
        Horse horse = horses.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        if (horse.getLifeStatus() != LifeStatus.ACTIVE || !needsFollowUp(horse)) {
            throw ApiException.conflict("Ngựa không có đợt theo dõi điều trị đang mở.");
        }
        var vet = users.findById(me.id()).orElseThrow();
        boolean recovered = Boolean.TRUE.equals(request.recovered());
        HealthStatus status = recovered ? HealthStatus.ELIGIBLE : horse.getHealthStatus();
        MedicalRecord exam = exams.save(MedicalRecord.builder()
                .examType(ExamType.FOLLOW_UP).horse(horse).vet(vet).examDate(LocalDateTime.now())
                .diagnosis(request.diagnosis().strip()).prescription(request.prescription())
                .treatmentPlan(request.treatmentPlan()).weightKg(request.weightKg())
                .symptoms(request.symptoms()).injuryLocation(request.injuryLocation())
                .severity(request.severity()).followUpDate(request.followUpDate())
                .healthStatusAfter(status).build());
        horse.setTreatmentFollowUp(!recovered);
        horse.setHealthStatus(status);
        if (request.weightKg() != null) horse.setWeightKg(request.weightKg());
        audit.log(vet, recovered ? "HORSE_TREATMENT_RECOVERY" : "HORSE_TREATMENT_EXAM",
                "medical_records", exam.getId(), horse.getCode());
        return TreatmentExamResponse.from(exam);
    }

    public static boolean needsFollowUp(Horse horse) {
        return horse.getTreatmentFollowUp() != null
                ? horse.getTreatmentFollowUp()
                : horse.getHealthStatus() != null && FOLLOW_UP_STATUSES.contains(horse.getHealthStatus());
    }

    private static PageRequest pageRequest(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw ApiException.badRequest("Trang phải từ 0, kích thước trang từ 1 đến 100.");
        }
        return PageRequest.of(page, size, Sort.by("id").ascending());
    }
}
