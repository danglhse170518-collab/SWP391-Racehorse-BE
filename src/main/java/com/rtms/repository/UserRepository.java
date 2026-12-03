package com.rtms.repository;

import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByPhone(String phone);

    boolean existsByRole_Code(RoleCode code);

    List<User> findByRole_CodeAndActiveTrue(RoleCode code);

    /** Chủ ngựa chưa xác minh email, tạo trước thời điểm cho trước và chưa có hồ sơ ngựa nào. */
    @Query("""
            select u from User u
            where u.role.code = com.rtms.entity.enums.RoleCode.HORSE_OWNER
              and u.emailVerified = false and u.createdAt < :before
              and not exists (select h.id from Horse h where h.owner = u)
            """)
    List<User> findUnverifiedOwnersCreatedBefore(LocalDateTime before);
}
