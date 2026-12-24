package com.rtms.config;

import com.rtms.entity.Horse;
import com.rtms.entity.OwnerProfile;
import com.rtms.entity.Role;
import com.rtms.entity.StaffProfile;
import com.rtms.entity.StableArea;
import com.rtms.entity.Stall;
import com.rtms.entity.StallAssignment;
import com.rtms.entity.Supply;
import com.rtms.entity.User;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.HorseBreed;
import com.rtms.entity.enums.HorseRegistrationStatus;
import com.rtms.entity.enums.HorseSex;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.ServicePackage;
import com.rtms.entity.enums.StallStatus;
import com.rtms.entity.enums.SupplyCategory;
import com.rtms.entity.enums.SupplyTxType;
import com.rtms.repository.SupplyRepository;
import com.rtms.service.SupplyService;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.OwnerProfileRepository;
import com.rtms.repository.RoleRepository;
import com.rtms.repository.StaffProfileRepository;
import com.rtms.repository.StableAreaRepository;
import com.rtms.repository.StallAssignmentRepository;
import com.rtms.repository.StallRepository;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/**
 * Seed data: 5 role và tài khoản Quản lý đầu tiên (SRS: tạo bằng seed data khi cài đặt).
 * Khi app.seed.demo-data = true: thêm bác sĩ thú y, người chăm ngựa và khu/ô chuồng mẫu để chạy thử.
 */
@Slf4j
@Component
@Profile("!shared-db")
@RequiredArgsConstructor
public class DataInitializer implements ApplicationRunner {

    /** Mật khẩu chung của các tài khoản demo (chỉ dùng ở máy dev). */
    static final String DEMO_PASSWORD = "Demo@123";

    private final com.rtms.repository.RoutineExamPlanRepository routinePlans;
    private final com.rtms.repository.PreventiveCareRepository preventiveCare;
    private final com.rtms.repository.ClubHolidayRepository demoHolidays;
    private final com.rtms.repository.VetShiftRepository demoShifts;
    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final StableAreaRepository areaRepository;
    private final StallRepository stallRepository;
    private final PasswordEncoder passwordEncoder;
    private final StaffProfileRepository staffProfileRepository;
    private final OwnerProfileRepository ownerProfileRepository;
    private final HorseRepository horseRepository;
    private final StallAssignmentRepository stallAssignmentRepository;

    private final SupplyRepository supplyRepository;
    private final SupplyService supplyService;
    private final org.springframework.transaction.PlatformTransactionManager transactionManager;
    private final com.rtms.repository.TrainingPlanTemplateRepository templateRepository;
    private final com.rtms.repository.TrainingPlanRepository planRepository;
    private final com.rtms.service.TrainingPlanService trainingPlanService;
    private final com.rtms.service.TrainingSessionService trainingSessionService;
    private final com.rtms.service.CareTaskService careTaskService;
    private final com.rtms.repository.CareTaskRepository careTaskRepository;
    private final com.rtms.service.DietPlanService dietPlanService;
    private final com.rtms.repository.DietPlanRepository dietPlanRepository;

    @org.springframework.beans.factory.annotation.Value("${app.seed.demo-horses:true}")
    private boolean demoHorses;

    @org.springframework.beans.factory.annotation.Value("${app.seed.demo-supplies:true}")
    private boolean demoSupplies;
    @org.springframework.beans.factory.annotation.Value("${app.seed.clean-roster:false}")
    private boolean cleanRoster;

    private final AppProperties props;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Override
    public void run(ApplicationArguments args) {
        // Phần chính commit trước; ngựa và vật tư demo chạy sau trong transaction riêng để thấy dữ liệu đã lưu.
        new org.springframework.transaction.support.TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> seedCore());
        optional("supplement category (enum)", this::allowSupplementInEnum);
        optional("supplement category (check)", this::allowSupplementInCheck);
        optional("supplement demo item", this::moveElectrolyteToSupplements);
        if (cleanRoster) return;
        optional("groom backfill", this::backfillHorseGrooms);
        if (props.seed().demoData()) {
            User manager = userRepository.findByEmailIgnoreCase("manager@rtms.local").orElse(null);
            optional("demo horses", () -> seedDemoHorses(manager));
            optional("demo supplies", () -> seedDemoSupplies(manager));
            optional("demo groom limit", this::rebalanceDemoGrooms);
            optional("demo free stalls", this::giveFreeDemoStallsToNewGrooms);
            optional("demo vet2 horses", this::giveDemoHorsesToVet2);
            if (demoHorses) {
                seedDemoWork();
                optional("demo fed meals", this::markOldDemoMealsFed);
            }
        }
    }

    /**
     * Ngựa demo không có ai bấm xác nhận nên các bữa cũ đều thành Bỏ lỡ; đổi thành đã cho ăn đủ để chủ ngựa xem được.
     * Chỉ làm một lần cho mỗi database: bữa bỏ lỡ về sau vẫn hiện đúng. Không trừ kho, không ghi chi phí.
     */
    void markOldDemoMealsFed() {
        String done = "demo.old_meals_fed";
        Integer ran = jdbc.queryForObject("SELECT COUNT(*) FROM system_settings WHERE setting_key = ?", Integer.class, done);
        if (ran != null && ran > 0) return;
        LocalDate yesterday = LocalDate.now().minusDays(1);
        int n = 0;
        for (var status : List.of(com.rtms.entity.enums.CareTaskStatus.MISSED, com.rtms.entity.enums.CareTaskStatus.PENDING)) {
            for (var task : careTaskRepository.findByStatusAndTaskDateLessThanEqual(status, yesterday)) {
                String code = task.getHorse().getCode();
                if (task.getTaskType() != com.rtms.entity.enums.CareTaskType.FEEDING || task.getDueTime() == null
                        || code == null || !code.startsWith("DEMO-")) continue;
                task.getItems().forEach(i -> i.setActualQuantity(i.getPlannedQuantity()));
                task.setStatus(com.rtms.entity.enums.CareTaskStatus.DONE);
                task.setDoneAt(task.getTaskDate().atTime(task.getDueTime()).plusMinutes(10));
                n++;
            }
        }
        jdbc.update("INSERT INTO system_settings (setting_key, setting_value, description) VALUES (?, ?, ?)",
                done, LocalDate.now().toString(), "Old missed meals of demo horses were marked as fed once");
        log.info("Marked {} old demo meals as fed", n);
    }

    private void seedCore() {
        for (RoleCode code : RoleCode.values()) {
            roleRepository.findByCode(code).orElseGet(() -> roleRepository.save(
                    Role.builder().code(code).name(code.getDisplayName()).build()));
        }

        if (cleanRoster) {
            boolean newRoster = userRepository.count() == 0 && horseRepository.count() == 0;
            if (newRoster) {
                seedCleanRoster();
            } else if (horseRepository.count() == 4 && userRepository.count() == 17
                    && horseRepository.findAll().stream().allMatch(h -> h.getCode() != null
                    && h.getCode().matches("RT-00[1-4]") && h.getLifeStatus() == LifeStatus.ACTIVE)
                    && userRepository.findByEmailIgnoreCase("manager@rtms.local").isPresent()
                    && !stallRepository.existsByCode("A-05")) {
                seedCleanRoster();
            }
            seedRosterVaccinations();
            // A manager may have deliberately stopped the initial plan.
            if (!newRoster) return;
            areaRepository.findByName("Khu A").filter(area -> !area.isMedicineStore()
                    && routinePlans.findByArea_Id(area.getId()).isEmpty()).ifPresent(area -> {
                var plan = new com.rtms.entity.RoutineExamPlan();
                var today = LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
                plan.setArea(area);
                plan.setStartDate(today);
                plan.setUpdatedOn(today);
                plan.setIntervalWeeks(1);
                plan.getShifts().put(java.time.DayOfWeek.MONDAY, com.rtms.entity.enums.ShiftType.MORNING);
                routinePlans.save(plan);
            });
            return;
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
        groomLimitTwo();
        allowHorseWithoutPhoto();
    }

    /**
     * Ngựa mới tạo hồ sơ chưa có ảnh (ảnh tải lên sau), V4 cho phép photo_url trống. DB chưa chạy V4 thì
     * tạo hồ sơ bị lỗi 500 "Column photo_url cannot be null": sửa cột khi khởi động, chỉ khi cột còn NOT NULL.
     */
    private void allowHorseWithoutPhoto() {
        try {
            var nullable = jdbc.queryForList("SELECT is_nullable FROM information_schema.columns WHERE table_schema = DATABASE()"
                    + " AND table_name = 'horses' AND column_name = 'photo_url'", String.class);
            if (nullable.size() == 1 && "NO".equalsIgnoreCase(nullable.get(0))) {
                jdbc.execute("ALTER TABLE horses MODIFY COLUMN photo_url VARCHAR(500) NULL");
                log.info("Column horses.photo_url now allows NULL");
            }
        } catch (RuntimeException e) {
            log.warn("Could not relax horses.photo_url: {}", e.getMessage());
        }
    }

    /**
     * Nhóm "Thực phẩm bổ sung" thêm sau: DB cũ có cột supplies.category kiểu ENUM (Hibernate tạo) chưa có SUPPLEMENT
     * nên không lưu được. Hibernate (ddl-auto=update) thường tự mở rộng; bước này phòng khi nó không làm được.
     */
    private void allowSupplementInEnum() {
        var types = jdbc.queryForList("SELECT column_type FROM information_schema.columns WHERE table_schema = DATABASE()"
                + " AND table_name = 'supplies' AND column_name = 'category'", String.class);
        String type = types.size() == 1 ? types.get(0) : "";
        if (!type.toLowerCase().startsWith("enum(") || type.contains("'SUPPLEMENT'")) return;
        jdbc.execute("ALTER TABLE supplies MODIFY COLUMN category "
                + type.substring(0, type.lastIndexOf(')')) + ",'SUPPLEMENT') NOT NULL");
    }

    /** Như trên, cho DB tạo bằng V1 (VARCHAR kèm CHECK ck_supplies_1) mà chưa chạy V26. */
    private void allowSupplementInCheck() {
        var checks = jdbc.queryForList("SELECT check_clause FROM information_schema.check_constraints"
                + " WHERE constraint_schema = DATABASE() AND constraint_name = 'ck_supplies_1'", String.class);
        if (checks.size() != 1 || checks.get(0).contains("SUPPLEMENT")) return;
        jdbc.execute("ALTER TABLE supplies DROP CHECK ck_supplies_1");
        jdbc.execute("ALTER TABLE supplies ADD CONSTRAINT ck_supplies_1"
                + " CHECK (category IN ('FEED','SUPPLEMENT','MEDICINE','TOOL'))");
    }

    /** Bột điện giải mẫu của DB cũ sang nhóm mới, chỉ khi chưa có món bổ sung nào (không ghi đè nhóm đã tự chỉnh). */
    private void moveElectrolyteToSupplements() {
        if (!supplyRepository.search(SupplyCategory.SUPPLEMENT, null, false).isEmpty()) return;
        int n = jdbc.update("UPDATE supplies SET category = 'SUPPLEMENT' WHERE code = 'FEED-ELEC' AND category = 'FEED'");
        if (n > 0) log.info("Moved FEED-ELEC to the SUPPLEMENT category");
    }

    /** Mỗi Groom tối đa 2 ngựa (Flow 04); chỉ đổi khi DB còn số cũ 8, không ghi đè số đã tự chỉnh. */
    private void groomLimitTwo() {
        try {
            int n = jdbc.update("UPDATE system_settings SET setting_value = '2', description = 'Most horses one Groom cares for, primary and covering' "
                    + "WHERE setting_key = 'groom.max_horses' AND setting_value = '8'");
            if (n > 0) log.info("Groom limit set to 2 horses");
        } catch (RuntimeException e) {
            log.warn("Could not update groom limit: {}", e.getMessage());
        }
    }

    /** Phí gói nhỏ để demo thanh toán PayOS; chỉ đổi khi DB còn đúng số cũ, không ghi đè số đã tự chỉnh. */
    private void lowerPackageFeesForDemo() {
        try {
            int n = jdbc.update("UPDATE system_settings SET setting_value = '12000' "
                    + "WHERE setting_key = 'fee.package.basic_monthly_vnd' AND setting_value IN ('6000000', '60000', '10000')")
                    + jdbc.update("UPDATE system_settings SET setting_value = '20000' "
                    + "WHERE setting_key = 'fee.package.advanced_monthly_vnd' AND setting_value IN ('10000000', '100000', '15000')");
            if (n > 0) log.info("Package fees set to 12000 / 20000 VND ({} rows)", n);
            log.info("Package settings in DB: {}", jdbc.queryForList("SELECT setting_key, setting_value FROM system_settings"
                    + " WHERE setting_key LIKE 'fee.package.%' OR setting_key LIKE 'package.%'"));
        } catch (RuntimeException e) {
            log.warn("Could not update package fees: {}", e.getMessage());
        }
    }

    // Only initialize an empty development database. Never reset user edits on restart.
    private void seedRosterVaccinations() {
        if (horseRepository.count() != 12 || preventiveCare.count() != 0
                || userRepository.findByEmailIgnoreCase("manager@rtms.local").isEmpty()) return;
        var horses = horseRepository.findAll();
        if (!horses.stream().allMatch(h -> h.getCode() != null && h.getCode().matches("RT-0(0[1-9]|1[0-2])")
                && h.getLifeStatus() == LifeStatus.ACTIVE && !h.isDeleted() && h.getVet() != null)) return;
        horses.sort(java.util.Comparator.comparing(Horse::getCode));
        var date = LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(1);
        for (int i = 0; i < horses.size(); i++) {
            while (date.getDayOfWeek() == java.time.DayOfWeek.SUNDAY || demoHolidays.existsById(date)) {
                date = date.plusDays(1);
            }
            preventiveCare.save(com.rtms.entity.PreventiveCare.builder().horse(horses.get(i))
                    .type(com.rtms.entity.PreventiveCare.Type.VACCINATION)
                    .status(com.rtms.entity.PreventiveCare.Status.SCHEDULED)
                    .dueDate(date).note("Lịch tiêm phòng minh họa").build());
            if (i % 2 == 1) date = date.plusDays(1);
        }
    }

    private void seedCleanRoster() {
        User manager = createDemoUser(RoleCode.CLUB_MANAGER, "Nguyễn Minh Quân", "manager@rtms.local", "0900000000");
        staffProfile(manager, null, "Quản lý câu lạc bộ");
        area("Medicine store", "Kho thuốc", true, false);
        area("Isolation area", "Khu cách ly", false, true);
        StableArea stable = area("Khu A", "Chuồng ngựa đua", false, false);
        record Entry(String owner, String vet, String trainer, String groom, String horse,
                     HorseBreed breed, HorseSex sex, String color, String birth, int kg, String image) {}
        var entries = List.of(
                new Entry("Trần Gia An", "Lê Minh Anh", "Đỗ Văn Nam", "Phan Hải Sơn", "Mây Trắng",
                        HorseBreed.ARABIAN, HorseSex.FEMALE, "Xám trắng", "2021-03-12", 426, "4/48/ArabMare.jpg"),
                new Entry("Lê Ngọc Mai", "Ngô Quốc Bảo", "Vũ Hoàng Long", "Đặng Thu Hà", "Gió Bạc",
                        HorseBreed.ARABIAN, HorseSex.MALE, "Xám", "2020-05-21", 441, "b/b1/Grey_Arabian_horse.jpg"),
                new Entry("Phạm Đức Huy", "Bùi Thu Lan", "Lý Hải Đăng", "Trương Gia Phúc", "Sấm Vang",
                        HorseBreed.THOROUGHBRED, HorseSex.MALE, "Nâu", "2022-02-15", 485, "9/98/Stallion.jpg"),
                new Entry("Võ Thanh Tú", "Hồ Đức Tâm", "Tô Minh Khang", "Lâm Mỹ Duyên", "Sao Mai",
                        HorseBreed.ARABIAN, HorseSex.FEMALE, "Nâu hạt dẻ", "2021-04-08", 432, "6/6e/Showhalterone.jpg"));
        LocalDateTime now = LocalDateTime.now();
        boolean upgrade = horseRepository.count() == 4;
        var extraNames = List.of("Bạch Vân", "Ngân Hà", "Hỏa Long", "Hoàng Hôn",
                "Tuyết Mai", "Bão Táp", "Lốc Xoáy", "Hổ Phách");
        var vets = new java.util.ArrayList<User>();
        for (int n = 1; n <= 12; n++) {
            int i = (n - 1) % 4 + 1;
            var e = entries.get(i - 1);
            User owner = createDemoUser(RoleCode.HORSE_OWNER, e.owner(), "owner" + i + "@rtms.local", "090000001" + i);
            User vet = createDemoUser(RoleCode.VETERINARIAN, e.vet(), "vet" + i + "@rtms.local", "090000002" + i);
            User trainer = createDemoUser(RoleCode.HEAD_TRAINER, e.trainer(), "trainer" + i + "@rtms.local", "090000003" + i);
            if (n <= 4) vets.add(vet);
            if (upgrade && n <= 4) continue;
            int g = (n - 1) % 6 + 1;
            String name = g <= 4 ? entries.get(g - 1).groom() : g == 5 ? "Hà Minh Tuấn" : "Võ Khánh Ly";
            User groom = createDemoUser(RoleCode.GROOM, name, "groom" + g + "@rtms.local", "090000004" + g);
            ownerProfile(owner, (20 + i) + " Nguyễn Du, TP.HCM", "031234567" + i);
            staffProfile(vet, "VET-00" + i, "Thú y ngựa đua");
            staffProfile(trainer, null, "Huấn luyện ngựa đua");
            staffProfile(groom, null, "Chăm sóc ngựa");
            Stall stall = stallRepository.save(Stall.builder().area(stable).code("A-%02d".formatted(n))
                    .groom(groom).status(StallStatus.OCCUPIED).build());
            Horse horse = horseRepository.save(Horse.builder().code("RT-%03d".formatted(n))
                    .name(n <= 4 ? e.horse() : extraNames.get(n - 5))
                    .photoUrl("https://upload.wikimedia.org/wikipedia/commons/" + e.image())
                    .breed(e.breed()).sex(e.sex()).color(e.color()).birthDate(LocalDate.parse(e.birth()))
                    .weightKg(BigDecimal.valueOf(e.kg() + n - i)).microchipId("704%012d".formatted(n))
                    .registrationNo("VN-RT-%04d".formatted(n)).declaredMedicalHistory("Chưa ghi nhận bệnh lý hoặc dị ứng.")
                    .owner(owner).trainer(trainer).vet(vet).stall(stall).groom(groom)
                    .healthStatus(HealthStatus.ELIGIBLE).lifeStatus(LifeStatus.ACTIVE)
                    .registrationStatus(HorseRegistrationStatus.APPROVED).registrationReviewedBy(manager)
                    .registrationSubmittedAt(now.minusDays(1)).registrationReviewedAt(now).admittedAt(now.toLocalDate())
                    .servicePackage(i % 2 == 0 ? ServicePackage.BASIC : ServicePackage.ADVANCED)
                    .packageDueDate(n == 12 ? now.toLocalDate().plusMonths(1) : null).build()); // chỉ ngựa cuối chưa trả tháng đầu (demo ca bị chặn)
            stallAssignmentRepository.save(StallAssignment.builder().horse(horse).stall(stall)
                    .movedInAt(now).movedBy(manager).reason("Nhập chuồng").build());
        }
        // One initial roster only. Subsequent weeks are managed via generate-week.
        var monday = LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"))
                .with(java.time.DayOfWeek.MONDAY);
        if (demoShifts.calendar(monday, monday.plusDays(6), null).isEmpty()) {
            for (int d = 0; d < 7; d++) {
                var day = monday.plusDays(d);
                if (demoHolidays.existsById(day)) continue;
                for (var shift : com.rtms.entity.enums.ShiftType.values()) {
                    int index = d == 6 ? 0 : (d * 2 + shift.ordinal()) % vets.size();
                    demoShifts.save(new com.rtms.entity.VetShift(vets.get(index), day, shift));
                }
            }
        }
    }

    private void seedDemo() {
        createDemoUser(RoleCode.VETERINARIAN, "Bác sĩ Demo", "vet@rtms.local", "0900000001");
        createDemoUser(RoleCode.HEAD_TRAINER, "HLV Demo", "trainer@rtms.local", "0900000002");
        User groom = createDemoUser(RoleCode.GROOM, "Người chăm ngựa Demo", "groom@rtms.local", "0900000003");

        // Đủ mỗi vai trò một tài khoản dùng ngay (không phải đổi mật khẩu), thêm HLV và Groom thứ hai để thử bàn giao.
        staffProfile(userRepository.findByEmailIgnoreCase("vet@rtms.local").orElse(null), "VET-DEMO-001", "Nội khoa");
        staffProfile(createDemoUser(RoleCode.VETERINARIAN, "Bác sĩ Demo 2", "vet2@rtms.local", "0900000014"), "VET-DEMO-002", "Ngoại khoa");
        staffProfile(createDemoUser(RoleCode.CLUB_MANAGER, "Quản lý Demo", "manager@rtms.local", "0900000004"), null, null);
        staffProfile(createDemoUser(RoleCode.HEAD_TRAINER, "HLV Demo 2", "trainer2@rtms.local", "0900000005"), null, "Đua cự ly ngắn");
        staffProfile(createDemoUser(RoleCode.GROOM, "Người chăm ngựa Demo 2", "groom2@rtms.local", "0900000006"), null, null);
        staffProfile(createDemoUser(RoleCode.GROOM, "Người chăm ngựa Demo 3", "groom3@rtms.local", "0900000008"), null, null);
        staffProfile(createDemoUser(RoleCode.GROOM, "Người chăm ngựa Demo 4", "groom4@rtms.local", "0900000009"), null, null);
        staffProfile(createDemoUser(RoleCode.GROOM, "Người chăm ngựa Demo 5", "groom5@rtms.local", "0900000010"), null, null);
        ownerProfile(createDemoUser(RoleCode.HORSE_OWNER, "Chủ ngựa Demo", "owner.demo@rtms.local", "0900000007"),
                "1 Lê Lợi, Quận 1, TP.HCM", "0312345678");
        ownerProfile(createDemoUser(RoleCode.HORSE_OWNER, "Nguyễn Văn An", "owner1@rtms.local", "0900000011"),
                "12 Nguyễn Huệ, Quận 1, TP.HCM", "0312345671");
        ownerProfile(createDemoUser(RoleCode.HORSE_OWNER, "Trần Thị Bình", "owner2@rtms.local", "0900000012"),
                "45 Lý Thường Kiệt, Quận 10, TP.HCM", "0312345672");
        ownerProfile(createDemoUser(RoleCode.HORSE_OWNER, "Lê Minh Cường", "owner3@rtms.local", "0900000013"),
                "8 Võ Văn Tần, Quận 3, TP.HCM", "0312345673");

        // Các tài khoản còn thiếu so với bộ 19 tài khoản của clean-roster, cùng email và họ tên.
        staffProfile(createDemoUser(RoleCode.VETERINARIAN, "Lê Minh Anh", "vet1@rtms.local", "0900000021"), "VET-DEMO-003", "Thú y ngựa đua");
        staffProfile(createDemoUser(RoleCode.VETERINARIAN, "Bùi Thu Lan", "vet3@rtms.local", "0900000023"), "VET-DEMO-004", "Thú y ngựa đua");
        staffProfile(createDemoUser(RoleCode.VETERINARIAN, "Hồ Đức Tâm", "vet4@rtms.local", "0900000024"), "VET-DEMO-005", "Thú y ngựa đua");
        staffProfile(createDemoUser(RoleCode.HEAD_TRAINER, "Đỗ Văn Nam", "trainer1@rtms.local", "0900000031"), null, "Huấn luyện ngựa đua");
        staffProfile(createDemoUser(RoleCode.HEAD_TRAINER, "Lý Hải Đăng", "trainer3@rtms.local", "0900000033"), null, "Huấn luyện ngựa đua");
        staffProfile(createDemoUser(RoleCode.HEAD_TRAINER, "Tô Minh Khang", "trainer4@rtms.local", "0900000034"), null, "Huấn luyện ngựa đua");
        staffProfile(createDemoUser(RoleCode.GROOM, "Phan Hải Sơn", "groom1@rtms.local", "0900000041"), null, "Chăm sóc ngựa");
        staffProfile(createDemoUser(RoleCode.GROOM, "Võ Khánh Ly", "groom6@rtms.local", "0900000046"), null, "Chăm sóc ngựa");
        ownerProfile(createDemoUser(RoleCode.HORSE_OWNER, "Võ Thanh Tú", "owner4@rtms.local", "0900000015"),
                "24 Nguyễn Du, TP.HCM", "0312345674");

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

    /** Dữ liệu demo chạy trong transaction riêng; lỗi chỉ ghi cảnh báo, không làm ứng dụng dừng khởi động. */
    private void optional(String what, Runnable work) {
        var tx = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        try {
            tx.executeWithoutResult(status -> work.run());
        } catch (RuntimeException e) {
            log.warn("Skipped {}: {}", what, e.getMessage());
        }
    }

    /**
     * Vật tư mẫu: thức ăn và dụng cụ nhập vào các khu chuồng thường, thuốc nhập vào kho thuốc (BR-44).
     * Mỗi lần nhập là một giao dịch mua (STOCK_IN). Vật tư đã có mã thì bỏ qua.
     */
    private void seedDemoSupplies(User manager) {
        if (!demoSupplies) return;
        List<StableArea> areas = areaRepository.findAll();
        List<StableArea> stables = areas.stream().filter(a -> !a.isMedicineStore() && !a.isQuarantine()).toList();
        List<StableArea> medicineStores = areas.stream().filter(StableArea::isMedicineStore).toList();
        Object[][] items = {
                // code, tên, loại, đơn vị, đơn giá, mức tối thiểu, số lượng nhập mỗi khu
                {"FEED-OAT", "Yến mạch", SupplyCategory.FEED, "kg", 15000, 50, 300},
                {"FEED-HAY", "Cỏ khô", SupplyCategory.FEED, "kg", 8000, 100, 500},
                {"FEED-BRAN", "Cám ngựa đua", SupplyCategory.FEED, "kg", 20000, 40, 200},
                {"FEED-CARROT", "Cà rốt", SupplyCategory.FEED, "kg", 12000, 20, 80},
                {"FEED-ELEC", "Bột điện giải", SupplyCategory.SUPPLEMENT, "gói", 30000, 10, 50},
                {"MED-PHENYL", "Phenylbutazone 1g (giảm đau, kháng viêm)", SupplyCategory.MEDICINE, "gói", 45000, 10, 60},
                {"MED-FLUNIXIN", "Flunixin 50mg/ml (giảm đau đau bụng)", SupplyCategory.MEDICINE, "lọ", 180000, 3, 15},
                {"MED-IVERMEC", "Ivermectin (tẩy giun)", SupplyCategory.MEDICINE, "ống", 90000, 5, 30},
                {"MED-PENICIL", "Penicillin G 1 triệu UI (kháng sinh)", SupplyCategory.MEDICINE, "lọ", 35000, 10, 40},
                {"MED-IODINE", "Povidone iodine 10% (sát trùng)", SupplyCategory.MEDICINE, "chai", 60000, 3, 12},
                {"MED-VITB", "Vitamin B tổng hợp", SupplyCategory.MEDICINE, "lọ", 70000, 3, 15},
                {"MED-VAC-FLU", "Vắc xin cúm ngựa", SupplyCategory.MEDICINE, "liều", 250000, 2, 10},
                {"MED-VAC-TET", "Vắc xin uốn ván", SupplyCategory.MEDICINE, "liều", 150000, 2, 10},
                {"TOOL-BRUSH", "Bàn chải chải lông", SupplyCategory.TOOL, "cái", 80000, 2, 6},
                {"TOOL-HOOFPICK", "Móc móng", SupplyCategory.TOOL, "cái", 50000, 2, 6},
                {"TOOL-BANDAGE", "Băng quấn chân", SupplyCategory.TOOL, "cuộn", 40000, 10, 30},
                {"TOOL-BEDDING", "Mùn cưa lót chuồng", SupplyCategory.TOOL, "bao", 60000, 10, 40},
        };
        for (Object[] d : items) {
            String code = (String) d[0];
            if (supplyRepository.existsByCodeIgnoreCase(code)) continue;
            SupplyCategory category = (SupplyCategory) d[2];
            BigDecimal price = BigDecimal.valueOf((Integer) d[4]);
            Supply supply = supplyRepository.save(Supply.builder().code(code).name((String) d[1]).category(category)
                    .unit((String) d[3]).unitPrice(price).minLevel(BigDecimal.valueOf((Integer) d[5])).active(true).build());
            for (StableArea area : category == SupplyCategory.MEDICINE ? medicineStores : stables) {
                supplyService.move(supply, area, BigDecimal.valueOf((Integer) d[6]), SupplyTxType.STOCK_IN, null,
                        manager, price, "PURCHASE", null, "Nhập kho dữ liệu mẫu");
            }
            log.info("Seeded demo supply {}", code);
        }
    }

    /**
     * Hai ngựa đã nhập trung tâm của chủ ngựa demo (một gói Nâng cao được đua, một gói Cơ bản) để chạy thử
     * huấn luyện, khám, chăm sóc, đăng ký đua và trả phí gói. Đã có mã thì bỏ qua.
     */
    private void seedDemoHorses(User manager) {
        if (!demoHorses) return;
        // mã, tên, giới tính, màu, gói, ảnh, chủ, HLV, Groom của ô chuồng, khu ưu tiên
        Object[][] demo = {
                {"DEMO-01", "Gió Bấc", HorseSex.MALE, "Nâu hạt dẻ", ServicePackage.ADVANCED, "https://upload.wikimedia.org/wikipedia/commons/d/de/Nokota_Horses_cropped.jpg",
                        "owner.demo@rtms.local", "trainer@rtms.local", "groom@rtms.local", "Khu A"},
                {"DEMO-02", "Mây Trắng", HorseSex.FEMALE, "Xám", ServicePackage.BASIC, "https://images.pexels.com/photos/52500/horse-herd-fog-nature-52500.jpeg?auto=compress&w=800",
                        "owner.demo@rtms.local", "trainer@rtms.local", "groom4@rtms.local", "Khu A"},
                {"DEMO-03", "Tia Chớp", HorseSex.MALE, "Đen", ServicePackage.ADVANCED, "https://upload.wikimedia.org/wikipedia/commons/d/de/Nokota_Horses_cropped.jpg",
                        "owner1@rtms.local", "trainer@rtms.local", "groom2@rtms.local", "Khu B"},
                {"DEMO-04", "Hoàng Kim", HorseSex.GELDING, "Vàng kem", ServicePackage.ADVANCED, "https://images.pexels.com/photos/52500/horse-herd-fog-nature-52500.jpeg?auto=compress&w=800",
                        "owner2@rtms.local", "trainer2@rtms.local", "groom2@rtms.local", "Khu B"},
                {"DEMO-05", "Sao Mai", HorseSex.FEMALE, "Nâu đỏ", ServicePackage.BASIC, "https://upload.wikimedia.org/wikipedia/commons/d/de/Nokota_Horses_cropped.jpg",
                        "owner3@rtms.local", "trainer2@rtms.local", "groom3@rtms.local", "Khu B"},
        };
        User vet = userRepository.findByEmailIgnoreCase("vet@rtms.local").orElse(null);
        for (Object[] d : demo) {
            String code = (String) d[0];
            if (horseRepository.existsByCode(code)) continue;
            User owner = userRepository.findByEmailIgnoreCase((String) d[6]).orElse(null);
            User trainer = userRepository.findByEmailIgnoreCase((String) d[7]).orElse(null);
            User groom = userRepository.findByEmailIgnoreCase((String) d[8]).orElse(null);
            if (owner == null) continue;
            List<Stall> free = stallRepository.findAvailableForAdmission();
            if (free.isEmpty()) {
                log.warn("No free stall for demo horse {}", code);
                return;
            }
            Stall stall = free.stream().filter(s -> s.getArea().getName().equals(d[9])).findFirst().orElse(free.get(0));
            if (groom != null) stall.setGroom(groom);
            Horse horse = horseRepository.save(Horse.builder().code(code).name((String) d[1]).photoUrl((String) d[5])
                    .breed(HorseBreed.THOROUGHBRED).birthDate(LocalDate.now().minusYears(4).withDayOfYear(1))
                    .sex((HorseSex) d[2]).color((String) d[3]).weightKg(new BigDecimal("480"))
                    .owner(owner).trainer(trainer).vet(vet).stall(stall).groom(groom)
                    .healthStatus(HealthStatus.ELIGIBLE).lifeStatus(LifeStatus.ACTIVE)
                    .registrationStatus(HorseRegistrationStatus.APPROVED).registrationReviewedBy(manager)
                    .registrationReviewedAt(LocalDateTime.now()).admittedAt(LocalDate.now().withDayOfMonth(1))
                    .servicePackage((ServicePackage) d[4]).build());
            stall.setStatus(StallStatus.OCCUPIED);
            stallAssignmentRepository.save(StallAssignment.builder().horse(horse).stall(stall)
                    .movedInAt(LocalDateTime.now()).movedBy(manager).reason("Ngựa demo").build());
            log.info("Seeded demo horse {} in stall {}", code, stall.getCode());
        }
    }

    /** Groom chuyển từ ô chuồng sang hồ sơ từng ngựa: ngựa chưa có Groom lấy Groom của ô đang ở. */
    private void backfillHorseGrooms() {
        int moved = 0;
        for (Horse h : horseRepository.findActiveWithStall()) {
            if (h.getGroom() == null && h.getStall().getGroom() != null) {
                h.setGroom(h.getStall().getGroom());
                moved++;
            }
        }
        if (moved > 0) log.info("Moved Groom from stall to {} horses", moved);
    }

    /** Chia ngựa demo cho hai bác sĩ: DEMO-04, DEMO-05 sang vet2. Chỉ đổi ngựa còn của vet@rtms.local. */
    private void giveDemoHorsesToVet2() {
        User vet = userRepository.findByEmailIgnoreCase("vet@rtms.local").orElse(null);
        User vet2 = userRepository.findByEmailIgnoreCase("vet2@rtms.local").orElse(null);
        if (vet == null || vet2 == null) return;
        for (String code : new String[]{"DEMO-04", "DEMO-05"}) {
            horseRepository.findAll().stream()
                    .filter(h -> code.equals(h.getCode()) && h.getVet() != null && h.getVet().getId().equals(vet.getId()))
                    .forEach(h -> {
                        h.setVet(vet2);
                        horseRepository.save(h);
                        log.info("Moved {} to vet2", code);
                    });
        }
    }

    /**
     * Mỗi Groom tối đa 2 ngựa: ô trống của Groom Demo (đã đủ 2 ngựa) giao cho groom4 (Khu A) và groom5 (Khu B)
     * để tiếp nhận ngựa mới có Groom nhận. Chỉ đổi ô trống còn của groom@rtms.local, không ghi đè ô đã tự chỉnh.
     */
    private void giveFreeDemoStallsToNewGrooms() {
        User groom = userRepository.findByEmailIgnoreCase("groom@rtms.local").orElse(null);
        User groom4 = userRepository.findByEmailIgnoreCase("groom4@rtms.local").orElse(null);
        User groom5 = userRepository.findByEmailIgnoreCase("groom5@rtms.local").orElse(null);
        if (groom == null || groom4 == null || groom5 == null) return;
        int moved = 0;
        for (Stall stall : stallRepository.findAvailableForAdmission()) {
            if (stall.getGroom() == null || !stall.getGroom().getId().equals(groom.getId())) continue;
            if (!stall.getCode().matches("[AB]-0[1-5]")) continue;
            stall.setGroom(stall.getCode().startsWith("A") ? groom4 : groom5);
            stallRepository.save(stall);
            moved++;
        }
        if (moved > 0) log.info("Gave {} free demo stalls to groom4 and groom5", moved);
    }

    /** Dữ liệu demo cũ: groom2 chăm 3 ngựa, chuyển DEMO-05 cho groom3 để đúng giới hạn 2 ngựa. */
    private void rebalanceDemoGrooms() {
        moveDemoHorse("DEMO-05", "groom2@rtms.local", "groom3@rtms.local");
        // DEMO-01 và DEMO-02 cùng HLV, cùng ca sáng: hai Groom khác nhau để không trùng Groom trong ca (GROOM_ALREADY_BOOKED).
        moveDemoHorse("DEMO-02", "groom@rtms.local", "groom4@rtms.local");
    }

    /** Chuyển ngựa demo từ Groom này sang Groom khác (kèm ô chuồng, việc chăm sóc và buổi tập chưa làm) nếu chưa ai đổi. */
    private void moveDemoHorse(String code, String fromEmail, String toEmail) {
        User from = userRepository.findByEmailIgnoreCase(fromEmail).orElse(null);
        User to = userRepository.findByEmailIgnoreCase(toEmail).orElse(null);
        if (from == null || to == null) return;
        horseRepository.findActiveWithStall().stream().filter(h -> code.equals(h.getCode()))
                .filter(h -> h.getGroom() != null && h.getGroom().getId().equals(from.getId()))
                .findFirst().ifPresent(h -> {
                    h.setGroom(to);
                    h.getStall().setGroom(to);
                    horseRepository.flush();
                    int tasks = jdbc.update("UPDATE care_tasks SET groom_id = ? WHERE horse_id = ? AND groom_id = ?"
                            + " AND status = 'PENDING' AND task_date >= ?", to.getId(), h.getId(), from.getId(),
                            java.sql.Date.valueOf(LocalDate.now()));
                    int sessions = jdbc.update("UPDATE training_sessions SET groom_id = ? WHERE groom_id = ?"
                            + " AND status = 'PLANNED' AND plan_id IN (SELECT id FROM training_plans WHERE horse_id = ?)",
                            to.getId(), from.getId(), h.getId());
                    log.info("Moved {} to {} ({} care tasks, {} sessions)", code, toEmail, tasks, sessions);
                });
    }

    private void ownerProfile(User owner, String address, String taxCode) {
        if (owner == null || ownerProfileRepository.findById(owner.getId()).isPresent()) return;
        ownerProfileRepository.save(OwnerProfile.builder().user(owner).address(address).taxCode(taxCode).build());
    }

    /**
     * Phân công việc cho các vai trò trên ngựa demo: giáo án 4 tuần do HLV phụ trách lập, 3 buổi tập trong tuần tới
     * có giao Groom (HLV 1 ca sáng, HLV 2 ca chiều), và việc chăm sóc hôm nay cho Groom. Đi qua service để giữ
     * đúng quy tắc; phần nào lỗi thì bỏ qua phần đó.
     */
    private void seedDemoWork() {
        LocalDate today = LocalDate.now();
        List<LocalDate> days = new java.util.ArrayList<>();
        for (LocalDate d = today.plusDays(1); days.size() < 3; d = d.plusDays(1)) {
            if (d.getDayOfWeek() == java.time.DayOfWeek.SUNDAY) continue;
            days.add(d);
            d = d.plusDays(1); // cách ngày để ngựa nghỉ
        }
        // Ba buổi phải cùng một tuần, nếu không buổi sang tuần sau vượt mức tăng cự ly tuần tối đa 20%.
        var mondayOf = java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY);
        if (!days.get(0).with(mondayOf).equals(days.get(2).with(mondayOf))) {
            LocalDate monday = today.with(mondayOf).plusWeeks(1);
            days = List.of(monday, monday.plusDays(2), monday.plusDays(4));
        }
        final List<LocalDate> workDays = days;
        for (int i = 1; i <= 5; i++) {
            String code = String.format("DEMO-%02d", i);
            optional("demo work " + code, () -> seedDemoHorseWork(code, today, workDays));
            // DEMO-05 để khẩu phần ở trạng thái chờ duyệt cho bác sĩ thử duyệt.
            boolean approve = i != 5;
            optional("demo diet " + code, () -> seedDemoDiet(code, approve));
        }
        optional("demo care tasks", () -> careTaskService.generateFor(today));
    }

    private void seedDemoHorseWork(String code, LocalDate today, List<LocalDate> days) {
        {
            Horse horse = horseRepository.findAll().stream().filter(h -> code.equals(h.getCode())).findFirst().orElse(null);
            if (horse == null || horse.getTrainer() == null) return;
            if (planRepository.existsActiveOverlapping(horse.getId(), today, today.plusDays(27))) return;
            boolean basic = horse.effectivePackage() == ServicePackage.BASIC;
            // Mẫu demo theo gói của ngựa: Cơ bản dùng "Nền tảng - Cơ bản", Nâng cao dùng "Tăng tải - Nâng cao" (không dùng mẫu hồi phục).
            var template = templateRepository.findAll().stream().filter(t -> t.isActive() && !t.isRecovery())
                    .filter(t -> t.getServicePackage() == (basic ? ServicePackage.BASIC : ServicePackage.ADVANCED))
                    .filter(t -> t.getMinAgeYears() == null || t.getMinAgeYears() <= 3)
                    .filter(t -> t.getName().startsWith(basic ? "Nền tảng" : "Tăng tải")).findFirst().orElse(null);
            if (template == null) return;
            var trainer = new com.rtms.config.security.AuthUser(horse.getTrainer().getId(), horse.getTrainer().getEmail(),
                    RoleCode.HEAD_TRAINER, java.util.Set.of(), false, null, null);
            Long[] planId = new Long[1];
            optional("demo plan " + code, () -> planId[0] = trainingPlanService.create(
                    new com.rtms.dto.request.CreateTrainingPlanRequest(horse.getId(), template.getId(), today,
                            today.plusDays(27), basic ? "Giữ thể lực nền" : "Tăng sức bền chuẩn bị giải"), trainer).id());
            if (planId[0] == null) return;
            var shift = "trainer2@rtms.local".equalsIgnoreCase(horse.getTrainer().getEmail())
                    ? com.rtms.entity.enums.ShiftType.AFTERNOON : com.rtms.entity.enums.ShiftType.MORNING;
            Long groomId = horse.getStall() == null || horse.getStall().getGroom() == null ? null
                    : horse.getStall().getGroom().getId();
            int min = template.getMinDistanceM() == null ? 1000 : template.getMinDistanceM();
            int max = template.getMaxDistanceM() == null ? min : template.getMaxDistanceM();
            for (int k = 0; k < days.size(); k++) {
                var request = new com.rtms.dto.request.SaveTrainingSessionRequest(days.get(k), shift, (min + max) / 2,
                        "4 vòng", com.rtms.entity.enums.Surface.TURF,
                        k == 1 ? com.rtms.entity.enums.SessionIntensity.MEDIUM : com.rtms.entity.enums.SessionIntensity.LIGHT,
                        groomId);
                optional("demo session " + code, () -> trainingSessionService.create(planId[0], request, trainer));
            }
            log.info("Seeded demo training plan for {}", code);
        }
    }

    /** Khẩu phần 3 bữa do HLV phụ trách đề xuất, bác sĩ phụ trách duyệt áp dụng từ hôm nay. */
    private void seedDemoDiet(String code, boolean approve) {
        Horse horse = horseRepository.findAll().stream().filter(h -> code.equals(h.getCode())).findFirst().orElse(null);
        if (horse == null || horse.getTrainer() == null || horse.getVet() == null) return;
        if (!dietPlanRepository.findByHorse_IdAndStatusIn(horse.getId(), java.util.EnumSet.allOf(
                com.rtms.entity.enums.DietPlanStatus.class)).isEmpty()) return;
        java.util.Map<String, Integer> ids = new java.util.HashMap<>();
        supplyRepository.findAll().forEach(x -> ids.put(x.getCode(), x.getId()));
        boolean heavy = horse.effectivePackage() == ServicePackage.ADVANCED;
        // bữa, mã thức ăn, lượng (kg hoặc gói)
        Object[][] items = {
                {com.rtms.entity.enums.Meal.MORNING, "FEED-OAT", heavy ? "2.5" : "2"},
                {com.rtms.entity.enums.Meal.MORNING, "FEED-HAY", "3"},
                {com.rtms.entity.enums.Meal.NOON, "FEED-HAY", "3"},
                {com.rtms.entity.enums.Meal.NOON, "FEED-CARROT", "0.5"},
                {com.rtms.entity.enums.Meal.EVENING, "FEED-BRAN", heavy ? "2" : "1.5"},
                {com.rtms.entity.enums.Meal.EVENING, "FEED-HAY", "4"},
                {com.rtms.entity.enums.Meal.EVENING, "FEED-ELEC", "1"},
        };
        List<com.rtms.dto.request.DietItemRequest> list = new java.util.ArrayList<>();
        for (Object[] it : items) {
            Integer id = ids.get((String) it[1]);
            if (id == null) return; // chưa có vật tư mẫu
            list.add(new com.rtms.dto.request.DietItemRequest((com.rtms.entity.enums.Meal) it[0], id,
                    new BigDecimal((String) it[2])));
        }
        var trainer = new com.rtms.config.security.AuthUser(horse.getTrainer().getId(), horse.getTrainer().getEmail(),
                RoleCode.HEAD_TRAINER, java.util.Set.of(), false, null, null);
        var plan = dietPlanService.propose(new com.rtms.dto.request.SaveDietPlanRequest(horse.getId(), list), trainer);
        if (approve) {
            var vet = new com.rtms.config.security.AuthUser(horse.getVet().getId(), horse.getVet().getEmail(),
                    RoleCode.VETERINARIAN, java.util.Set.of(), false, null, null);
            dietPlanService.approve(plan.id(), new com.rtms.dto.request.ApproveDietPlanRequest(LocalDate.now(),
                    "Khẩu phần mẫu"), vet);
        }
        log.info("Seeded demo diet plan for {} ({})", code, approve ? "active" : "waiting for vet");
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
