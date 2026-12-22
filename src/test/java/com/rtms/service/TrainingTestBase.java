package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

/** Dữ liệu và hàm dùng chung cho các test Flow 02 (giáo án huấn luyện). Mỗi test chạy trong transaction rồi huỷ. */
@SpringBootTest
@Transactional
@org.springframework.context.annotation.Import(TrainingTestBase.FixedClock.class)
public abstract class TrainingTestBase {

    /**
     * Ngày "hôm nay" của test: Thứ Tư gần nhất không sau ngày thật (giờ 10:00 Việt Nam, để dedupe thông báo theo giờ thật vẫn đúng) để kết quả giống nhau dù chạy test vào thứ mấy. Thứ Năm, Sáu, Bảy sau đó đặt được; TODAY + 4 là Chủ nhật.
     */
    protected static final LocalDate TODAY = LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"))
            .with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.WEDNESDAY));
    protected static final LocalDate THURSDAY = TODAY.plusDays(1);
    protected static final LocalDate FRIDAY = TODAY.plusDays(2);
    protected static final LocalDate SATURDAY = TODAY.plusDays(3);
    protected static final LocalDate SUNDAY = TODAY.plusDays(4);
    protected static final LocalDate MONDAY = TODAY.plusDays(5);

    @org.springframework.boot.test.context.TestConfiguration
    static class FixedClock {
        @org.springframework.context.annotation.Bean
        @org.springframework.context.annotation.Primary
        TestClock fixedClock() {
            return new TestClock();
        }
    }

    /** Cho phép kiểm thử một đợt điều trị kéo dài nhiều ngày. Mỗi luồng mặc định bắt đầu lúc 10h. */
    protected static final class TestClock extends java.time.Clock {
        private final ThreadLocal<LocalDate> day = ThreadLocal.withInitial(() -> TODAY);

        public void moveTo(LocalDate date) { day.set(date); }
        public void reset() { day.remove(); }
        @Override public java.time.ZoneId getZone() { return com.rtms.config.ClockConfig.VIETNAM; }
        @Override public java.time.Clock withZone(java.time.ZoneId zone) { return java.time.Clock.fixed(instant(), zone); }
        @Override public Instant instant() { return day.get().atTime(10, 0).atZone(getZone()).toInstant(); }
    }

    @Autowired protected com.rtms.repository.VetShiftRepository dutyRoster;

    protected void assignMorningDuty(User doctor) {
        dutyRoster.save(new com.rtms.entity.VetShift(doctor, TODAY, com.rtms.entity.enums.ShiftType.MORNING));
    }

    @Autowired protected UserRepository users;
    @Autowired protected RoleRepository roles;
    @Autowired protected HorseRepository horses;
    @Autowired protected StableAreaRepository areas;
    @Autowired protected StallRepository stalls;
    @Autowired protected NotificationRepository notifications;
    @Autowired protected MedicalRecordRepository medicalRecords;
    @Autowired protected TrainingPlanTemplateRepository templates;
    @Autowired protected TrainingPlanRepository plans;
    @Autowired protected TrainingSessionRepository sessions;
    @Autowired protected VitalSignRepository vitalSigns;
    @Autowired protected ThresholdAlertRepository alerts;
    @Autowired protected TrainingLockRepository locks;

    protected User trainer, otherTrainer, vet, groom, otherGroom, manager, owner;
    protected Horse horse;

    @BeforeEach
    void baseSetUp() {
        trainer = user("ht@flow2.test", RoleCode.HEAD_TRAINER);
        otherTrainer = user("ht2@flow2.test", RoleCode.HEAD_TRAINER);
        vet = user("vet@flow2.test", RoleCode.VETERINARIAN);
        groom = user("groom@flow2.test", RoleCode.GROOM);
        otherGroom = user("groom2@flow2.test", RoleCode.GROOM);
        manager = user("cm@flow2.test", RoleCode.CLUB_MANAGER);
        owner = user("owner@flow2.test", RoleCode.HORSE_OWNER);
        horse = horse("HF2001", "Sấm Chớp", 4, HealthStatus.ELIGIBLE);
    }

    protected User user(String email, RoleCode role) {
        return users.save(User.builder().role(roles.findByCode(role).orElseThrow()).fullName("Test " + role)
                .email(email).phone(String.format("09%08d", Math.abs(email.hashCode()) % 100_000_000))
                .passwordHash("x").emailVerified(true).build());
    }

    /** Ngựa đang ở trung tâm, có Head Trainer phụ trách, vet và ô chuồng do {@link #groom} chăm. */
    protected Horse horse(String code, String name, int ageYears, HealthStatus health) {
        StableArea area = areas.findAll().stream().filter(a -> "Khu F2".equals(a.getName())).findFirst()
                .orElseGet(() -> areas.save(StableArea.builder().name("Khu F2").build()));
        Stall stall = stalls.save(Stall.builder().area(area).code("S-" + code).groom(groom).build());
        return horses.save(Horse.builder().code(code).name(name).photoUrl("/uploads/h.jpg").sex(HorseSex.MALE)
                .birthDate(LocalDate.now().minusYears(ageYears).minusDays(10)).owner(owner).trainer(trainer).vet(vet)
                .stall(stall).healthStatus(health).lifeStatus(LifeStatus.ACTIVE).build());
    }

    protected AuthUser auth(User u) {
        return new AuthUser(u.getId(), u.getEmail(), u.getRole().getCode(), Set.of(), false, "t", Instant.now());
    }

    /** Mẫu Nâng cao khởi tạo tương ứng với giai đoạn cũ (mẫu mới không còn phase; tên theo seeder). */
    protected TrainingPlanTemplate template(TrainingPhase phase) {
        String prefix = switch (phase) {
            case BASE -> "Nền tảng";
            case BUILD -> "Tăng tải";
            case PEAK -> "Đỉnh cao";
            case TAPER -> "Giảm tải";
            case RECOVERY -> "Hồi phục";
        };
        return templates.findByName(prefix + " - Nâng cao").orElseThrow();
    }

    /** Mẫu Cơ bản khởi tạo: "Nền tảng", "Tăng tải", "Giảm tải" hoặc "Hồi phục". */
    protected TrainingPlanTemplate basicTemplate(String prefix) {
        return templates.findByName(prefix + " - Cơ bản").orElseThrow();
    }

    /** Lưu thẳng một giáo án đang áp dụng (bỏ qua luật tạo) để test các luật khác. */
    protected TrainingPlan plan(Horse h, TrainingPhase phase, LocalDate start, LocalDate end) {
        TrainingPlan p = TrainingPlan.builder().horse(h).trainer(h.getTrainer()).template(template(phase)).phase(phase)
                .startDate(start).endDate(end).status(PlanStatus.ACTIVE).build();
        p.copyParametersFrom(p.getTemplate(), false);
        return plans.save(p);
    }

    /** Lưu thẳng một buổi tập (bỏ qua luật tạo). */
    protected TrainingSession session(TrainingPlan plan, LocalDate date, LocalTime time, int distance,
                                      SessionIntensity intensity, SessionStatus status) {
        return sessions.save(TrainingSession.builder().plan(plan).sessionDate(date).startTime(time).distanceM(distance)
                .surface(Surface.TURF).intensity(intensity).status(status).build());
    }

    protected MedicalRecord record(Horse h) {
        return medicalRecords.save(MedicalRecord.builder().horse(h).vet(vet).examType(ExamType.INCIDENT)
                .examDate(LocalDateTime.now()).severity(Severity.MODERATE).build());
    }

    protected List<String> titlesOf(User u) {
        return notifications.findByUser_IdOrderByIdDesc(u.getId(), PageRequest.of(0, 100)).stream()
                .map(Notification::getTitle).toList();
    }

    protected static HttpStatus statusOf(Throwable e) {
        return ((ApiException) e).getStatus();
    }

    protected static LocalDateTime hoursAgo(long hours) {
        // Cùng đồng hồ cố định với service (hôm nay 10:00), để các mốc 24h/48h khớp nhau.
        return TODAY.atTime(10, 0).minusHours(hours);
    }

    @org.springframework.beans.factory.annotation.Autowired
    protected InjuryCheckService injuryChecks;

    protected InjuryCheckService.Form clearChecklist() {
        var ok = com.rtms.entity.InjuryCheck.Finding.NORMAL;
        return new InjuryCheckService.Form(ok, ok, ok, ok, ok,
                com.rtms.entity.InjuryCheck.Decision.READY_FOR_CLEARANCE, "Đã kiểm tra hôm nay");
    }
}
