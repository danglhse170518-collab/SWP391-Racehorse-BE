package com.rtms.repository;

import com.rtms.entity.PreventiveCareTemplate;
import org.springframework.data.repository.Repository;

import java.util.Optional;

public interface PreventiveCareTemplateRepository extends Repository<PreventiveCareTemplate, Long> {
    Optional<PreventiveCareTemplate> findFirstByOrderByIdDesc();
    PreventiveCareTemplate save(PreventiveCareTemplate template);
}
