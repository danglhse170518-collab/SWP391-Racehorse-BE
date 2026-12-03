package com.rtms.repository;
import com.rtms.entity.HorseDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface HorseDocumentRepository extends JpaRepository<HorseDocument,Long> {
 List<HorseDocument> findByHorseIdOrderByUploadedAtDesc(Long horseId);
 Optional<HorseDocument> findByIdAndHorseId(Long id,Long horseId);
}
