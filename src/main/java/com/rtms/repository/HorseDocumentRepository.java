package com.rtms.repository;

import com.rtms.entity.HorseDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface HorseDocumentRepository extends JpaRepository<HorseDocument, Long> {

    List<HorseDocument> findByHorseIdOrderByUploadedAtDesc(Long horseId);

    boolean existsByHorseId(Long horseId);

    Optional<HorseDocument> findByIdAndHorseId(Long id, Long horseId);
}
