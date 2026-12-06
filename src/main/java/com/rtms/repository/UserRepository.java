package com.rtms.repository;

import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByRole_Code(RoleCode code);

    List<User> findByRole_CodeAndActiveTrue(RoleCode code);

    long countByRole_CodeAndActiveTrue(RoleCode code);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCaseAndIdNot(String email, Long id);

    boolean existsByPhone(String phone);

    boolean existsByPhoneAndIdNot(String phone, Long id);

    /** Danh sách tài khoản cho Club Manager; q là chuỗi "%...%" đã viết thường hoặc null. */
    @Query("""
            select u from User u
            where (:role is null or u.role.code = :role) and (:active is null or u.active = :active)
              and (:q is null or lower(u.fullName) like :q or lower(u.email) like :q or u.phone like :q)""")
    Page<User> search(@Param("role") RoleCode role, @Param("active") Boolean active, @Param("q") String q,
                      Pageable pageable);

    /** Mốc thu hồi token của một tài khoản (AccountRevocations nạp lại khi khởi động). */
    interface TokenRevocation {
        Long getId();

        LocalDateTime getTokensValidAfter();
    }

    @Query("select u.id as id, u.tokensValidAfter as tokensValidAfter from User u where u.tokensValidAfter > :since")
    List<TokenRevocation> findTokenRevocationsSince(@Param("since") LocalDateTime since);

    @Query("""
            select u from User u
            where u.role.code = com.rtms.entity.enums.RoleCode.HORSE_OWNER
              and u.emailVerified = false and u.createdAt < :before
              and not exists (select h.id from Horse h where h.owner = u)
            """)
    List<User> findUnverifiedOwnersCreatedBefore(@Param("before") LocalDateTime before);
}
