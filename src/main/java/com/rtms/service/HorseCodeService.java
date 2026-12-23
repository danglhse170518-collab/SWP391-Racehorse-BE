package com.rtms.service;

import com.rtms.entity.HorseCodeCounter;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
@RequiredArgsConstructor
public class HorseCodeService {
    private final EntityManager em;
    private final HorseRepository horses;

    // Keep the counter locked until the horse and its dossier commit or roll back.
    @Transactional(propagation = Propagation.MANDATORY)
    public String nextCode() {
        var counter = em.find(HorseCodeCounter.class, 1, LockModeType.PESSIMISTIC_WRITE);
        if (counter == null) {
            // Hibernate-created schemas without the migration seed.
            counter = new HorseCodeCounter(horses.count());
            em.persist(counter);
        }
        String code;
        do {
            long number = counter.increment();
            if (number > 9_999_999) {
                throw ApiException.conflict("Đã vượt giới hạn mã ngựa.");
            }
            code = String.format(Locale.ROOT, "HR-%04d", number);
        } while (horses.existsByCode(code));
        return code;
    }
}
