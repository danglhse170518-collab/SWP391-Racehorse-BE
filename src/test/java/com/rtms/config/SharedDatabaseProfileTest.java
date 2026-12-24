package com.rtms.config;

import com.rtms.entity.Role;
import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import com.rtms.repository.RoleRepository;
import com.rtms.repository.UserRepository;
import com.rtms.service.CareTaskJobs;
import com.rtms.service.RaceEntryJobs;
import com.rtms.service.RoutineExamJobs;
import com.rtms.service.TrainingJobs;
import com.rtms.service.TrainingPlanSnapshotBackfill;
import com.rtms.service.TrainingTemplateSeeder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles("shared-db")
@AutoConfigureMockMvc
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:sharedprofile;MODE=MySQL;DB_CLOSE_DELAY=-1",
        // Only this isolated in-memory database needs a schema created by Hibernate.
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class SharedDatabaseProfileTest {
    @Autowired ApplicationContext context;
    @Autowired UserRepository users;

    @Test
    void skipsInitializersAndCatchUpJobsEvenWithDemoDataEnabled() {
        for (Class<?> type : List.of(DataInitializer.class, TrainingTemplateSeeder.class,
                TrainingPlanSnapshotBackfill.class, CareTaskJobs.class, RaceEntryJobs.class,
                RoutineExamJobs.class, TrainingJobs.class)) {
            assertThat(context.getBeanNamesForType(type)).as(type.getSimpleName()).isEmpty();
        }
        assertThat(users.count()).isZero();
    }

    @Test
    void disablesScheduling() {
        assertThat(context.getBeansOfType(ScheduledAnnotationBeanPostProcessor.class)).isEmpty();
    }

    @Test
    @Transactional
    void existingAccountCanLogIn(@Autowired MockMvc mvc, @Autowired RoleRepository roles,
                                @Autowired PasswordEncoder encoder) throws Exception {
        var role = roles.save(Role.builder().code(RoleCode.GROOM).name(RoleCode.GROOM.getDisplayName()).build());
        users.saveAndFlush(User.builder().role(role).fullName("Test Groom").email("groom@example.org")
                .passwordHash(encoder.encode("TestOnly123!")).build());

        mvc.perform(post("/api/auth/login").contentType("application/json").content("""
                {"email":"groom@example.org","password":"TestOnly123!"}
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("GROOM"));
    }
}
