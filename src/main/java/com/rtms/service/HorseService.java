package com.rtms.service;

import com.rtms.entity.Horse;
import com.rtms.entity.User;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class HorseService {

    /** Ngựa còn cần người phụ trách: đang ở trung tâm hoặc chờ nhập chuồng. */
    public static final Set<LifeStatus> IN_CARE = EnumSet.of(LifeStatus.ACTIVE, LifeStatus.PENDING_ADMISSION);

    private final HorseRepository horseRepository;

    @Transactional(readOnly = true)
    public Horse getById(Long id) {
        return horseRepository.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
    }

    @Transactional(readOnly = true)
    public List<Horse> horsesOfTrainer(Long trainerId) {
        return horseRepository.findByTrainer_IdAndLifeStatusInOrderByName(trainerId, IN_CARE);
    }

    @Transactional(readOnly = true)
    public List<Horse> horsesOfVet(Long vetId) {
        return horseRepository.findByVet_IdAndLifeStatusInOrderByName(vetId, IN_CARE);
    }

    /** Số ngựa còn ở trung tâm hoặc chờ nhập chuồng của chủ ngựa. */
    @Transactional(readOnly = true)
    public long countOwnerHorsesInCare(Long ownerId) {
        return horseRepository.countByOwner_IdAndLifeStatusIn(ownerId, IN_CARE);
    }

    /** Chuyển ngựa đang phụ trách của HLV cũ sang HLV mới. Trả về số ngựa. */
    @Transactional
    public int handOverTrainer(Long fromTrainerId, User to) {
        List<Horse> horses = horsesOfTrainer(fromTrainerId);
        horses.forEach(h -> h.setTrainer(to));
        return horses.size();
    }

    /** Chuyển ngựa đang phụ trách của bác sĩ thú y cũ sang bác sĩ mới. Trả về số ngựa. */
    @Transactional
    public int handOverVet(Long fromVetId, User to) {
        List<Horse> horses = horsesOfVet(fromVetId);
        horses.forEach(h -> h.setVet(to));
        return horses.size();
    }

    /** Ngựa đang ở trung tâm và có ô chuồng, kèm khu và Groom phụ trách (Flow 04). */
    @Transactional(readOnly = true)
    public List<Horse> activeInStalls() {
        return horseRepository.findInStallsByLifeStatus(LifeStatus.ACTIVE);
    }
}
