package com.rtms.config;

import com.rtms.entity.OwnerProfile;
import com.rtms.entity.Role;
import com.rtms.entity.StaffProfile;
import com.rtms.entity.StableArea;
import com.rtms.entity.Stall;
import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import com.rtms.repository.OwnerProfileRepository;
import com.rtms.repository.RoleRepository;
import com.rtms.repository.StaffProfileRepository;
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
    private final StaffProfileRepository staffProfileRepository;
    private final OwnerProfileRepository ownerProfileRepository;
    private final AppProperties props;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        for (RoleCode code : RoleCode.values()) {
            roleRepository.findByCode(code).orElseGet(() -> roleRepository.save(
                    Role.builder().code(code).name(code.getDisplayName()).build()));
        }

        if (!userRepository.existsByRole_Code(RoleCode.CLUB_MANAGER)) {
            AppProperties.Seed seed = props.seed();
            createUser(RoleCode.CLUB_MANAGER, seed.adminFullName(), seed.adminEmail(), seed.adminPhone(),
                    seed.adminPassword(), true);
            log.info("Seeded first Club Manager account: {}", seed.adminEmail());
        }

        if (props.seed().demoData()) {
            seedDemo();
        }
        lowerPackageFeesForDemo();
    }

    /** Phí gói nhỏ để demo thanh toán PayOS; chỉ đổi khi DB còn đúng số cũ, không ghi đè số đã tự chỉnh. */
    private void lowerPackageFeesForDemo() {
        try {
            int n = jdbc.update("UPDATE system_settings SET setting_value = '60000' "
                    + "WHERE setting_key = 'fee.package.basic_monthly_vnd' AND setting_value = '6000000'")
                    + jdbc.update("UPDATE system_settings SET setting_value = '100000' "
                    + "WHERE setting_key = 'fee.package.advanced_monthly_vnd' AND setting_value = '10000000'");
            if (n > 0) log.info("Package fees set to 60000 / 100000 VND ({} rows)", n);
        } catch (RuntimeException e) {
            log.warn("Could not update package fees: {}", e.getMessage());
        }
    }

    private void seedDemo() {
        createDemoUser(RoleCode.VETERINARIAN, "Bác sĩ Demo", "vet@rtms.local", "0900000001");
        createDemoUser(RoleCode.HEAD_TRAINER, "HLV Demo", "trainer@rtms.local", "0900000002");
        User groom = createDemoUser(RoleCode.GROOM, "Người chăm ngựa Demo", "groom@rtms.local", "0900000003");

        // Đủ mỗi vai trò một tài khoản dùng ngay (không phải đổi mật khẩu), thêm HLV và Groom thứ hai để thử bàn giao.
        staffProfile(userRepository.findByEmailIgnoreCase("vet@rtms.local").orElse(null), "VET-DEMO-001", "Nội khoa");
        staffProfile(createDemoUser(RoleCode.CLUB_MANAGER, "Quản lý Demo", "manager@rtms.local", "0900000004"), null, null);
        staffProfile(createDemoUser(RoleCode.HEAD_TRAINER, "HLV Demo 2", "trainer2@rtms.local", "0900000005"), null, "Đua cự ly ngắn");
        staffProfile(createDemoUser(RoleCode.GROOM, "Người chăm ngựa Demo 2", "groom2@rtms.local", "0900000006"), null, null);
        User owner = createDemoUser(RoleCode.HORSE_OWNER, "Chủ ngựa Demo", "owner.demo@rtms.local", "0900000007");
        if (owner != null && ownerProfileRepository.findById(owner.getId()).isEmpty()) {
            ownerProfileRepository.save(OwnerProfile.builder().user(owner)
                    .address("1 Lê Lợi, Quận 1, TP.HCM").taxCode("0312345678").build());
        }

        // Kho thuốc và khu cách ly giống V3__seed_reference_data.sql (khi database do Hibernate tự tạo).
        area("Medicine store", "Medicines used by prescriptions (BR-44)", true, false);
        area("Isolation area", "Stalls for horses in quarantine", false, true);
        for (String areaCode : new String[]{"A", "B"}) {
            StableArea area = area("Khu " + areaCode, "Khu chuồng mẫu " + areaCode, false, false);
            for (int i = 1; i <= 5; i++) {
                String code = areaCode + "-" + String.format("%02d", i);
                if (!stallRepository.existsByCode(code)) {
                    stallRepository.save(Stall.builder().area(area).code(code).groom(groom).build());
                    log.info("Seeded demo stall {}", code);
                }
            }
        }
    }

    private StableArea area(String name, String description, boolean medicineStore, boolean quarantine) {
        return areaRepository.findByName(name).orElseGet(() -> areaRepository.save(StableArea.builder()
                .name(name).description(description).medicineStore(medicineStore).quarantine(quarantine).build()));
    }

    /** Tạo tài khoản demo nếu chưa có; số điện thoại đã bị người khác dùng thì bỏ qua (trả về null) để app vẫn khởi động. */
    private User createDemoUser(RoleCode role, String name, String email, String phone) {
        var existing = userRepository.findByEmailIgnoreCase(email);
        if (existing.isPresent()) return existing.get();
        if (userRepository.existsByPhone(phone)) {
            log.warn("Skipped demo account {}: phone {} is already used", email, phone);
            return null;
        }
        log.info("Seeded demo account {}", email);
        return createUser(role, name, email, phone, DEMO_PASSWORD, false);
    }

    private void staffProfile(User user, String licenseNumber, String specialty) {
        if (user == null || staffProfileRepository.existsById(user.getId())) return;
        if (licenseNumber != null && staffProfileRepository.existsByLicenseNumberIgnoreCase(licenseNumber)) licenseNumber = null;
        staffProfileRepository.save(StaffProfile.builder().user(user).licenseNumber(licenseNumber)
                .specialty(specialty).experienceYears(3).build());
    }

    private User createUser(RoleCode roleCode, String name, String email, String phone, String password,
                            boolean mustChange) {
        Role role = roleRepository.findByCode(roleCode).orElseThrow();
        return userRepository.save(User.builder()
                .role(role)
                .fullName(name)
                .email(email.trim().toLowerCase(Locale.ROOT))
                .phone(phone)
                .passwordHash(passwordEncoder.encode(password))
                .active(true)
                .emailVerified(true)
                .mustChangePassword(mustChange)
                .build());
    }
}
