package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.SaveTrainingSessionRequest;
import com.rtms.dto.response.TrainingSessionResponse;
import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.repository.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tranh chấp thật giữa nhiều giao dịch (không bọc test trong transaction): giành ca, chỗ cuối, dời ca ngược chiều.
 * Dữ liệu tự tạo và tự xoá theo id để không ảnh hưởng các test khác dùng chung H2.
 */
@SpringBootTest
@Import(TrainingTestBase.FixedClock.class)
class TrainingShiftConcurrencyTest {

    private static final LocalDate DAY = TrainingTestBase.THURSDAY;
    private static final LocalDate DAY2 = TrainingTestBase.FRIDAY;

    @Autowired TrainingSessionService sessionService;
    @Autowired PlatformTransactionManager txm;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired HorseRepository horses;
    @Autowired StableAreaRepository areas;
    @Autowired StallRepository stalls;
    @Autowired TrainingPlanRepository plans;
    @Autowired TrainingPlanTemplateRepository templates;
    @Autowired TrainingSessionRepository sessions;
    @Autowired TrainingShiftSlotRepository slots;
    @Autowired NotificationRepository notifications;

    private TransactionTemplate tx;
    private final List<Long> userIds = new ArrayList<>();
    private final List<Long> horseIds = new ArrayList<>();
    private final List<Integer> stallIds = new ArrayList<>();
    private final List<Long> planIds = new ArrayList<>();
    private Integer areaId;
    private User trainerA, trainerB;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(txm);
        tx.executeWithoutResult(s -> {
            trainerA = user("cc-a@flow2.test", RoleCode.HEAD_TRAINER);
            trainerB = user("cc-b@flow2.test", RoleCode.HEAD_TRAINER);
            areaId = areas.save(StableArea.builder().name("Khu CC " + System.nanoTime()).build()).getId();
        });
    }

    @AfterEach
    void cleanUp() {
        tx.executeWithoutResult(s -> {
            slots.deleteAll();
            planIds.forEach(id -> sessions.deleteAll(sessions.findByPlan_IdOrderBySessionDateAscStartTimeAscIdAsc(id)));
            planIds.forEach(plans::deleteById);
            horseIds.forEach(horses::deleteById);
            stallIds.forEach(stalls::deleteById);
            areas.deleteById(areaId);
            userIds.forEach(id -> {
                notifications.deleteAll(notifications.findAll().stream().filter(n -> n.getUser().getId().equals(id)).toList());
                users.deleteById(id);
            });
        });
    }

    private User user(String email, RoleCode role) {
        User u = users.save(User.builder().role(roles.findByCode(role).orElseThrow()).fullName("CC " + role)
                .email(email).phone(String.format("09%08d", Math.abs(email.hashCode()) % 100_000_000))
                .passwordHash("x").emailVerified(true).build());
        userIds.add(u.getId());
        return u;
    }

    /** Ngựa mới do {@code trainer} phụ trách cùng giáo án đang chạy; trả id giáo án. */
    private Long horseWithPlan(String code, User trainer) {
        return tx.execute(s -> {
            Stall stall = stalls.save(Stall.builder().area(areas.findById(areaId).orElseThrow()).code("S-" + code).build());
            stallIds.add(stall.getId());
            Horse h = horses.save(Horse.builder().code(code).name("Ngựa " + code).photoUrl("/uploads/h.jpg").sex(HorseSex.MALE)
                    .birthDate(LocalDate.now().minusYears(4)).trainer(trainer).stall(stall)
                    .healthStatus(HealthStatus.ELIGIBLE).lifeStatus(LifeStatus.ACTIVE).build());
            horseIds.add(h.getId());
            TrainingPlan p = plans.save(TrainingPlan.builder().horse(h).trainer(trainer)
                    .template(templates.findByActiveTrueOrderByIdAsc().stream().filter(t -> t.getPhase() == TrainingPhase.BASE).findFirst().orElseThrow())
                    .phase(TrainingPhase.BASE).startDate(TrainingTestBase.TODAY).endDate(TrainingTestBase.TODAY.plusDays(60))
                    .status(PlanStatus.ACTIVE).build());
            planIds.add(p.getId());
            return p.getId();
        });
    }

    private static AuthUser auth(User u) {
        return new AuthUser(u.getId(), u.getEmail(), u.getRole().getCode(), Set.of(), false, "t", Instant.now());
    }

    private static SaveTrainingSessionRequest req(LocalDate date, ShiftType shift) {
        return new SaveTrainingSessionRequest(date, shift, 1200, null, Surface.TURF, SessionIntensity.LIGHT, null);
    }

    /** Chạy các việc cùng lúc (chốt bằng latch); trả kết quả từng việc: phản hồi hoặc ApiException. */
    private List<Object> race(List<Callable<TrainingSessionResponse>> jobs) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(jobs.size());
        CountDownLatch ready = new CountDownLatch(jobs.size());
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Object>> futures = new ArrayList<>();
        for (var job : jobs) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                try {
                    return job.call();
                } catch (ApiException e) {
                    return e;
                }
            }));
        }
        ready.await();
        go.countDown();
        List<Object> results = new ArrayList<>();
        for (var f : futures) results.add(f.get(30, TimeUnit.SECONDS));
        pool.shutdownNow();
        return results;
    }

    private static String code(Object r) {
        return r instanceof ApiException e ? e.getCode() : null;
    }

    @Test
    void twoTrainersClaimingTheSameFreeShiftLeaveExactlyOneHolder() throws Exception {
        Long planA = horseWithPlan("CCA1", trainerA);
        Long planB = horseWithPlan("CCB1", trainerB);
        var results = race(List.of(
                () -> sessionService.create(planA, req(DAY, ShiftType.MORNING), auth(trainerA)),
                () -> sessionService.create(planB, req(DAY, ShiftType.MORNING), auth(trainerB))));

        assertThat(results.stream().filter(r -> r instanceof TrainingSessionResponse)).hasSize(1);
        assertThat(results.stream().map(TrainingShiftConcurrencyTest::code).filter(Objects::nonNull)).containsExactly("SHIFT_HELD");
        assertThat(slots.lockHolderReadOnly(DAY, "MORNING")).isPresent();
    }

    @Test
    void theHolderCompetingForTheLastPlacesNeverExceedsThree() throws Exception {
        List<Long> planIdsOfA = new ArrayList<>();
        for (int i = 1; i <= 5; i++) planIdsOfA.add(horseWithPlan("CCA" + i, trainerA));
        List<Callable<TrainingSessionResponse>> jobs = planIdsOfA.stream()
                .<Callable<TrainingSessionResponse>>map(p -> () -> sessionService.create(p, req(DAY, ShiftType.AFTERNOON), auth(trainerA)))
                .toList();
        var results = race(jobs);

        assertThat(results.stream().filter(r -> r instanceof TrainingSessionResponse)).hasSize(3);
        assertThat(results.stream().map(TrainingShiftConcurrencyTest::code).filter(Objects::nonNull)).containsOnly("SHIFT_FULL");
        assertThat(sessions.findOccupying(DAY, TrainingShiftService.OCCUPYING)).hasSize(3);
    }

    @Test
    void movesInOppositeDirectionsDoNotDeadlock() throws Exception {
        Long planA = horseWithPlan("CCA1", trainerA);
        Long planB = horseWithPlan("CCB1", trainerB);
        Long a = sessionService.create(planA, req(DAY, ShiftType.MORNING), auth(trainerA)).id();
        Long b = sessionService.create(planB, req(DAY2, ShiftType.AFTERNOON), auth(trainerB)).id();

        var results = race(List.of(
                () -> sessionService.update(a, req(DAY2, ShiftType.AFTERNOON), auth(trainerA)),
                () -> sessionService.update(b, req(DAY, ShiftType.MORNING), auth(trainerB))));

        // Mỗi bên hoặc dời được hoặc bị SHIFT_HELD; điều bắt buộc là cả hai kết thúc (không deadlock, không lỗi hạ tầng).
        assertThat(results).allSatisfy(r -> assertThat(r instanceof TrainingSessionResponse || "SHIFT_HELD".equals(code(r))).isTrue());
    }

    private static SaveTrainingSessionRequest reqWithGroom(LocalDate date, ShiftType shift, User groom) {
        return new SaveTrainingSessionRequest(date, shift, 1200, null, Surface.TURF, SessionIntensity.LIGHT, groom.getId());
    }

    @Test
    void sameGroomForTwoHorsesInTheSameShiftOnlyOneSucceeds() throws Exception {
        User groom = tx.execute(s -> user("cc-g1@flow2.test", RoleCode.GROOM));
        Long plan1 = horseWithPlan("CCG1", trainerA);
        Long plan2 = horseWithPlan("CCG2", trainerA);
        var results = race(List.of(
                () -> sessionService.create(plan1, reqWithGroom(DAY, ShiftType.MORNING, groom), auth(trainerA)),
                () -> sessionService.create(plan2, reqWithGroom(DAY, ShiftType.MORNING, groom), auth(trainerA))));

        assertThat(results.stream().filter(r -> r instanceof TrainingSessionResponse)).hasSize(1);
        assertThat(results.stream().map(TrainingShiftConcurrencyTest::code).filter(Objects::nonNull)).containsExactly("GROOM_ALREADY_BOOKED");
        assertThat(sessions.findOccupying(DAY, TrainingShiftService.OCCUPYING)).hasSize(1);
    }

    @Test
    void assigningTheSameGroomToTwoSessionsInTheSameShiftOnlyOneSucceeds() throws Exception {
        User g1 = tx.execute(s -> user("cc-g2@flow2.test", RoleCode.GROOM));
        User g2 = tx.execute(s -> user("cc-g3@flow2.test", RoleCode.GROOM));
        User target = tx.execute(s -> user("cc-g4@flow2.test", RoleCode.GROOM));
        Long plan1 = horseWithPlan("CCG3", trainerA);
        Long plan2 = horseWithPlan("CCG4", trainerA);
        Long s1 = sessionService.create(plan1, reqWithGroom(DAY, ShiftType.AFTERNOON, g1), auth(trainerA)).id();
        Long s2 = sessionService.create(plan2, reqWithGroom(DAY, ShiftType.AFTERNOON, g2), auth(trainerA)).id();

        var results = race(List.of(
                () -> sessionService.assignGroom(s1, target.getId(), auth(trainerA)),
                () -> sessionService.assignGroom(s2, target.getId(), auth(trainerA))));

        assertThat(results.stream().filter(r -> r instanceof TrainingSessionResponse)).hasSize(1);
        assertThat(results.stream().map(TrainingShiftConcurrencyTest::code).filter(Objects::nonNull)).containsExactly("GROOM_ALREADY_BOOKED");
    }
}
