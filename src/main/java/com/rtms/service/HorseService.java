package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.CommitmentConfirmation;
import com.rtms.dto.request.SaveHorseRequest;
import com.rtms.dto.request.AdmitRequest;
import com.rtms.dto.request.ScheduleArrivalRequest;
import com.rtms.dto.response.AdmissionResponse;
import com.rtms.dto.response.HorseDocumentResponse;
import com.rtms.dto.response.HorseResponse;
import com.rtms.dto.response.HorseMedicalHistoryResponse;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.Horse;
import com.rtms.entity.User;
import com.rtms.entity.enums.DocumentType;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.HorseRegistrationStatus;
import com.rtms.response.PageResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Optional;

public interface HorseService {
    PageResponse<HorseResponse> list(AuthUser user, String search, LifeStatus status,
                                     HorseRegistrationStatus registrationStatus, HealthStatus healthStatus, int page, int size);

    PageResponse<HorseMedicalHistoryResponse> medicalHistory(Long id, AuthUser user, boolean weightsOnly, int page, int size);

    /** Các liều cho thuốc của một đơn: giờ uống, đã cho chưa, ai cho, lúc nào. */
    java.util.List<com.rtms.dto.response.MedicationDoseResponse> medicationDoses(Long id, Long prescriptionId, AuthUser user);

    Horse getById(Long id);

    HorseResponse get(Long id, AuthUser user);

    HorseResponse create(SaveHorseRequest request, AuthUser user);

    HorseResponse update(Long id, SaveHorseRequest request, AuthUser user);

    HorseResponse submit(Long id, AuthUser user, CommitmentConfirmation confirmation);

    default HorseResponse approve(Long id, Integer stallId, AuthUser user) {
        return approveWithStaff(id, new AdmitRequest(stallId), user);
    }

    HorseResponse approveWithStaff(Long id, AdmitRequest request, AuthUser user);

    HorseResponse cancel(Long id, String reason, AuthUser user);

    AdmissionResponse approveDossier(Long id, AuthUser user);

    HorseResponse referToVet(Long id, ScheduleArrivalRequest request, AuthUser user);

    Optional<AdmissionResponse> review(Long id, AuthUser user);

    List<AvailableStall> availableStalls(AuthUser user);

    record AvailableStall(Integer id, String code, String areaName) {}

    HorseResponse reject(Long id, String reason, AuthUser user);

    void delete(Long id, AuthUser user);

    HorseResponse photo(Long id, AuthUser user, MultipartFile file);

    void deletePhoto(Long id, AuthUser user);

    List<HorseDocumentResponse> documents(Long id, AuthUser user);

    AdmissionService.DocumentFile documentFile(Long id, Long documentId, AuthUser user);

    HorseDocumentResponse document(Long id, Long documentId, DocumentType type, MultipartFile file, AuthUser user);

    void deleteDocument(Long id, Long documentId, AuthUser user);

    List<Horse> horsesOfTrainer(Long trainerId);
    List<Horse> horsesOfVet(Long vetId);
    long countOwnerHorsesInCare(Long ownerId);
    int handOverTrainer(Long fromTrainerId, User to);
    int handOverVet(Long fromVetId, User to);
    List<Horse> activeInStalls();
}
