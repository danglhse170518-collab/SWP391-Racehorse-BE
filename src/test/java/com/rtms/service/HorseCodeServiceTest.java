package com.rtms.service;

import com.rtms.entity.HorseCodeCounter;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(showSql = false)
@Import(HorseCodeService.class)
class HorseCodeServiceTest {
    @Autowired EntityManager em;
    @Autowired HorseCodeService codes;

    @Test
    void issuesConsecutiveCodesIndependentlyOfHorseIds() {
        em.persist(new HorseCodeCounter(17));
        em.flush();
        em.clear();
        assertThat(codes.nextCode()).isEqualTo("HR-0018");
        em.flush();
        em.clear();
        assertThat(codes.nextCode()).isEqualTo("HR-0019");
        assertThat(codes.nextCode()).isEqualTo("HR-0020");
    }
}
