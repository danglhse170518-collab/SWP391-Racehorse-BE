package com.rtms.repository;

import com.rtms.entity.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    Page<Notification> findByUser_IdOrderByIdDesc(Long userId, Pageable pageable);

    long countByUser_IdAndReadFalse(Long userId);

    boolean existsByUser_IdAndLink(Long userId, String link);

    Page<Notification> findByUser_IdAndLinkStartingWithOrderByIdDesc(Long userId, String prefix, Pageable pageable);

    /** Đã gửi thông báo cùng tiêu đề cho người này kể từ một thời điểm chưa (job nhắc không gửi trùng; Flow 02). */
    boolean existsByUser_IdAndTitleAndCreatedAtAfter(Long userId, String title, java.time.LocalDateTime since);
}
