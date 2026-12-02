package com.rtms.config;

import com.rtms.entity.Role;
import com.rtms.entity.StableArea;
import com.rtms.entity.Stall;
import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import com.rtms.repository.RoleRepository;
import com.rtms.repository.StableAreaRepository;
import com.rtms.repository.StallRepository;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/**
 * Seed data: 5 role và tài khoản Quản lý đầu tiên (SRS: tạo bằng seed data khi cài đặt).
 * Khi app.seed.demo-data = true: thêm bác sĩ thú y, người chăm ngựa và khu/ô chuồng mẫu để chạy thử.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements ApplicationRunner {

    /** Mật khẩu chung của các tài khoản demo (chỉ dùng ở máy dev). */
    static final String DEMO_PASSWORD = "Demo@123";

    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final StableAreaRepository areaRepository;
    private final StallRepository stallRepository;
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
            createUser(RoleCode.CLUB_MANAGER, seed.adminFullName(), seed.adminEmail(), seed.adminPassword(), true);
            log.info("Seeded first Club Manager account: {}", seed.adminEmail());
        }

        if (props.seed().demoData()) {
            seedDemo();
        }
    }

    private void seedDemo() {
        createDemoUser(RoleCode.VETERINARIAN, "Bác sĩ Demo", "vet@rtms.local");
        createDemoUser(RoleCode.HEAD_TRAINER, "HLV Demo", "trainer@rtms.local");
        User groom = createDemoUser(RoleCode.GROOM, "Người chăm ngựa Demo", "groom@rtms.local");

        if (areaRepository.count() == 0) {
            areaRepository.save(StableArea.builder().name("Kho thuốc").description("Kho thuốc và vật tư y tế")
                    .medicineStore(true).build());
            for (String areaCode : new String[]{"A", "B"}) {
                StableArea area = areaRepository.save(StableArea.builder()
                        .name("Khu " + areaCode).description("Khu chuồng mẫu " + areaCode).build());
                for (int i = 1; i <= 5; i++) {
                    stallRepository.save(Stall.builder().area(area).code(areaCode + "-" + String.format("%02d", i))
                            .groom(groom).active(true).build());
                }
            }
            log.info("Seeded demo stable areas and stalls");
        }
    }

    private User createDemoUser(RoleCode role, String name, String email) {
        return userRepository.findByEmailIgnoreCase(email)
                .orElseGet(() -> {
                    log.info("Seeded demo account {} / {}", email, DEMO_PASSWORD);
                    return createUser(role, name, email, DEMO_PASSWORD, false);
                });
    }

    private User createUser(RoleCode roleCode, String name, String email, String password, boolean mustChange) {
        Role role = roleRepository.findByCode(roleCode).orElseThrow();
        return userRepository.save(User.builder()
                .role(role)
                .fullName(name)
                .email(email.trim().toLowerCase(Locale.ROOT))
                .passwordHash(passwordEncoder.encode(password))
                .active(true)
                .emailVerified(true)
                .mustChangePassword(mustChange)
                .build());
    }
}
