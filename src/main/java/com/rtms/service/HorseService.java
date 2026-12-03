package com.rtms.service;

import com.rtms.entity.Horse;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class HorseService {

    private final HorseRepository horseRepository;

    @Transactional(readOnly = true)
    public Horse getById(Long id) {
        return horseRepository.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
    }

    /** Ngựa đang ở trung tâm và có ô chuồng, kèm khu và Groom phụ trách (Flow 04). */
    @Transactional(readOnly = true)
    public List<Horse> activeInStalls() {
        return horseRepository.findInStallsByLifeStatus(LifeStatus.ACTIVE);
    }
}
