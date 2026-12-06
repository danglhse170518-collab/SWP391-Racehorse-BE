package com.rtms.repository;

import com.rtms.entity.Supply;
import com.rtms.entity.enums.SupplyCategory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface SupplyRepository extends JpaRepository<Supply, Integer> {
    boolean existsByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCaseAndIdNot(String code, Integer id);

    @Query("""
            select s from Supply s
            where (:category is null or s.category = :category)
              and (:activeOnly = false or s.active = true)
              and (:q is null or lower(s.name) like lower(concat('%', :q, '%'))
                   or lower(s.code) like lower(concat('%', :q, '%')))
            order by s.category, s.name""")
    List<Supply> search(@Param("category") SupplyCategory category, @Param("q") String q,
                        @Param("activeOnly") boolean activeOnly);
}
