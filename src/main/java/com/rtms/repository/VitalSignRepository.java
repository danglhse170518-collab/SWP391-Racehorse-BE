package com.rtms.repository;

import com.rtms.entity.VitalSign;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface VitalSignRepository extends JpaRepository<VitalSign, Long> {

    List<VitalSign> findBySession_IdOrderByRecordedAtDescIdDesc(Long sessionId);

    List<VitalSign> findBySession_IdIn(Collection<Long> sessionIds);
}
