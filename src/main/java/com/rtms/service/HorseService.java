package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.PapersCheckRequest;
import com.rtms.dto.request.SaveHorseRequest;
import com.rtms.dto.response.AdmissionResponse;
import com.rtms.dto.response.HorseDocumentResponse;
import com.rtms.dto.response.HorseResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.User;
import com.rtms.entity.enums.DocumentType;
import com.rtms.entity.enums.HorseRegistrationStatus;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.response.PageResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface HorseService {
    Set<LifeStatus> IN_CARE = Set.of(LifeStatus.ACTIVE, LifeStatus.PENDING_ADMISSION);

    PageResponse<HorseResponse> list(AuthUser user, String search, LifeStatus status,
                                     HorseRegistrationStatus registrationStatus, int page, int size);

    Horse getById(Long id);
    HorseResponse get(Long id, AuthUser user);
    HorseResponse create(SaveHorseRequest request, AuthUser user);
    HorseResponse update(Long id, SaveHorseRequest request, AuthUser user);
    HorseResponse submit(Long id, AuthUser user);
    HorseResponse approve(Long id, Integer stallId, AuthUser user);
    HorseResponse referToVet(Long id, PapersCheckRequest papers, AuthUser user);
    Optional<AdmissionResponse> review(Long id, AuthUser user);
    List<AvailableStall> availableStalls(AuthUser user);
    HorseResponse reject(Long id, String reason, AuthUser user);
    void delete(Long id, AuthUser user);
    HorseResponse photo(Long id, AuthUser user, MultipartFile file);
    void deletePhoto(Long id, AuthUser user);
    List<HorseDocumentResponse> documents(Long id, AuthUser user);
    HorseDocumentResponse document(Long id, Long documentId, DocumentType type, MultipartFile file, AuthUser user);
    void deleteDocument(Long id, Long documentId, AuthUser user);

    List<Horse> horsesOfTrainer(Long trainerId);
    List<Horse> horsesOfVet(Long vetId);
    long countOwnerHorsesInCare(Long ownerId);
    int handOverTrainer(Long fromTrainerId, User to);
    int handOverVet(Long fromVetId, User to);
    List<Horse> activeInStalls();

    record AvailableStall(Integer id, String code, String areaName) {}
}
