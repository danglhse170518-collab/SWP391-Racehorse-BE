package com.rtms.config;

import com.rtms.entity.Role;
import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import com.rtms.repository.RoleRepository;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/** Seeds the five roles and the first Club Manager (SRS: created by seed data at install). */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements ApplicationRunner {

    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AppProperties props;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        for (RoleCode code : RoleCode.values()) {
            roleRepository.findByCode(code).orElseGet(() -> roleRepository.save(
                    Role.builder().code(code).name(code.getDisplayName()).build()));
        }

        if (!userRepository.existsByRole_Code(RoleCode.CLUB_MANAGER)) {
            AppProperties.Seed seed = props.seed();
            Role manager = roleRepository.findByCode(RoleCode.CLUB_MANAGER).orElseThrow();
            userRepository.save(User.builder()
                    .role(manager)
                    .fullName(seed.adminFullName())
                    .email(seed.adminEmail().trim().toLowerCase(Locale.ROOT))
                    .passwordHash(passwordEncoder.encode(seed.adminPassword()))
                    .active(true)
                    .emailVerified(true)
                    .mustChangePassword(true)
                    .build());
            log.info("Seeded first Club Manager account: {}", seed.adminEmail());
        }
    }
}
