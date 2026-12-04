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

    /** Trạng thái tối thiểu để bộ lọc JWT kiểm tra mỗi request mà không nạp role và quyền. */
    interface AccessState {
        Boolean getActive();

        LocalDateTime getTokensValidAfter();
    }

    @Query("select u.active as active, u.tokensValidAfter as tokensValidAfter from User u where u.id = :id")
    Optional<AccessState> findAccessState(@Param("id") Long id);
}
