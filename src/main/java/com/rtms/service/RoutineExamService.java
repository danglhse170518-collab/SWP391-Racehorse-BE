package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.RoutineExamRequest;
import com.rtms.dto.response.RoutineExamResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.MedicalRecord;
import com.rtms.entity.enums.ExamType;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.CostCategory;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.MedicalRecordRepository;
import com.rtms.repository.UserRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class RoutineExamService {
    private final HorseRepository horses;
    private final RaceEntryService raceEntries;
    private final MedicalRecordRepository exams;
    private final UserRepository users;
    private final AuditLogService audit;
    private final RoutineExamScheduleService schedule;
    private final VetShiftService calendar;
    private final CostEntryService costs;

    @Transactional
    public RoutineExamResponse record(Long id, AuthUser me, RoutineExamRequest request) {
        boolean scheduled = request.scheduledFor() != null || request.stallId() != null;
        if (scheduled) calendar.lockCalendar();
        Horse horse = horses.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        requireActive(horse);
        if (request.healthStatus() == HealthStatus.ELIGIBLE && HorseTreatmentService.needsFollowUp(horse)) {
            throw ApiException.conflict("Vui lòng xác nhận hết bệnh bằng phiếu tái khám trong Theo dõi điều trị.");
        }
        var stall = scheduled ? schedule.requireDueSlot(horse, request.scheduledFor(), request.stallId(), me.id()) : null;
        var locations = HorseTreatmentService.injuryLocations(request.injuryLocation(), request.injuryLocations());
        var vet = users.findById(me.id()).orElseThrow();
        MedicalRecord exam = MedicalRecord.builder()
                .examType(ExamType.ROUTINE)
                .horse(horse).vet(vet).examDate(LocalDateTime.now())
                .healthStatusAfter(request.healthStatus()).weightKg(request.weightKg()).examFee(request.examFee())
                .routineScheduledFor(request.scheduledFor()).routineStall(stall)
                .diagnosis(request.note() == null ? null : request.note().strip()).build();
        exam.setInjuryLocations(locations);
        exams.save(exam);
        // Gói nâng cao đã gồm phí khám định kỳ: lưu phí trên phiếu nhưng không ghi chi phí cho chủ ngựa.
        if (horse.effectivePackage() != com.rtms.entity.enums.ServicePackage.ADVANCED) {
            costs.record(horse, CostCategory.MEDICAL, exam.getExamFee(), "EXAM", exam.getId(),
                    "Khám định kỳ", exam.getExamDate().toLocalDate());
        }
        horse.setHealthStatus(request.healthStatus());
        horse.setTreatmentFollowUp(request.healthStatus() != HealthStatus.ELIGIBLE);
        horse.setWeightKg(request.weightKg());
        raceEntries.cancelForMedicalRestriction(horse);
        audit.log(vet, "HORSE_ROUTINE_EXAM", "medical_records", exam.getId(),
                "Kiểm tra sức khỏe ngựa " + horse.getCode());
        return RoutineExamResponse.from(exam);
    }

    @Transactional(readOnly = true)
    public PageResponse<RoutineExamResponse> history(Long id, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw ApiException.badRequest("Trang phải từ 0, kích thước trang từ 1 đến 100.");
        }
        horses.findById(id).filter(horse -> !horse.isDeleted())
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        return PageResponse.of(exams.findByHorse_IdAndExamTypeOrderByExamDateDescIdDesc(
                id, ExamType.ROUTINE, PageRequest.of(page, size)), RoutineExamResponse::from);
    }

    private void requireActive(Horse horse) {
        if (horse.getLifeStatus() != LifeStatus.ACTIVE) {
            throw ApiException.conflict("Chỉ ghi kiểm tra sức khỏe cho ngựa đang ở trang trại.");
        }
    }
}
