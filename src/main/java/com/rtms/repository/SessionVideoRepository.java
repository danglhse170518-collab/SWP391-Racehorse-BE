package com.rtms.repository;

import com.rtms.entity.SessionVideo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface SessionVideoRepository extends JpaRepository<SessionVideo, Long> {

    List<SessionVideo> findBySession_IdIn(Collection<Long> sessionIds);
}
