package com.rtms.repository;

import com.rtms.entity.InjuryCheck;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDateTime;
import java.util.List;

public interface InjuryCheckRepository extends JpaRepository<InjuryCheck, Long> {
    List<InjuryCheck> findByHorse_IdAndCheckedAtGreaterThanEqualAndCheckedAtLessThanOrderByCheckedAtDescIdDesc(
            Long horseId, LocalDateTime start, LocalDateTime end);
}
