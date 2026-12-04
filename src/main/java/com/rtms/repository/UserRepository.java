package com.rtms.repository;

import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByPhone(String phone);

    boolean existsByRole_Code(RoleCode code);

    List<User> findByRole_CodeAndActiveTrue(RoleCode code);

    /** Tìm tài khoản theo vai trò, trạng thái và từ khoá (search đã ở dạng '%từ khoá%' viết thường, hoặc null). */
    @Query("""
            select u from User u
            where u.role.code in :roles
              and (:active is null or u.active = :active)
              and (:search is null or lower(u.fullName) like :search
                   or lower(u.email) like :search or u.phone like :search)
            """)
    Page<User> searchAccounts(Collection<RoleCode> roles, Boolean active, String search, Pageable pageable);

    /** Chủ ngựa chưa xác minh email, tạo trước thời điểm cho trước và chưa có hồ sơ ngựa nào. */
    @Query("""
            select u from User u
            where u.role.code = com.rtms.entity.enums.RoleCode.HORSE_OWNER
              and u.emailVerified = false and u.createdAt < :before
              and not exists (select h.id from Horse h where h.owner = u)
            """)
    List<User> findUnverifiedOwnersCreatedBefore(LocalDateTime before);
}
