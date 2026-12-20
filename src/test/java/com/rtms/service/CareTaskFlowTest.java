package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.*;
import com.rtms.dto.response.CareTaskResponse;
import com.rtms.dto.response.DietPlanResponse;
import com.rtms.dto.response.SupplyRequestResponse;
import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Flow 04: khẩu phần → sinh việc → Groom xác nhận → trừ kho, chi phí, cảnh báo → phiếu yêu cầu, kiểm kê. */
@SpringBootTest
@Transactional
class CareTaskFlowTest {

    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean VetDutyService duty;
    @Autowired UserRepository users;
    @Autowired com.rtms.repository.VetShiftRepository vetShifts;
    @Autowired RoleRepository roles;
    @Autowired StableAreaRepository areas;
    @Autowired StallRepository stalls;
    @Autowired HorseRepository horses;
    @Autowired SupplyRepository supplies;
    @Autowired NotificationRepository notifications;
    @Autowired CareTaskRepository careTasks;
    @Autowired DietPlanService dietPlanService;
    @Autowired CareTaskService careTaskService;
    @Autowired CareTaskSettings settings;
    @Autowired IncidentService incidents;
    @Autowired SupplyService supplyService;
    @Autowired SupplyRequestService supplyRequestService;
    @Autowired StockCountService stockCountService;
    @Autowired StallService stallService;
    @Autowired CostEntryService costEntryService;

    User trainer, vet, groom, otherGroom, owner, manager;
    StableArea area;
    Horse horse;
    Supply oats;

    @BeforeEach
    void setUp() {
        // Giả định chưa có ai trực ca; xoá ca trực mà test khác (không rollback) có thể để lại cho hôm nay.
        vetShifts.deleteAll();
        trainer = user("ht@flow4.test", RoleCode.HEAD_TRAINER);
        vet = user("vet@flow4.test", RoleCode.VETERINARIAN);
        groom = user("groom@flow4.test", RoleCode.GROOM);
        otherGroom = user("groom2@flow4.test", RoleCode.GROOM);
        owner = user("owner@flow4.test", RoleCode.HORSE_OWNER);
        manager = user("cm@flow4.test", RoleCode.CLUB_MANAGER);
        area = areas.save(StableArea.builder().name("Khu A flow4").build());
        Stall stall = stalls.save(Stall.builder().area(area).code("A-F4-01").groom(groom).build());
        horse = horses.save(Horse.builder().code("HF4001").name("Gió Bắc").photoUrl("/uploads/horse.jpg").sex(HorseSex.MALE).owner(owner)
                .stall(stall).lifeStatus(LifeStatus.ACTIVE).build());
        oats = supplies.save(Supply.builder().code("F4-OAT").name("Yến mạch").category(SupplyCategory.FEED)
                .unit("kg").unitPrice(new BigDecimal("20000")).minLevel(new BigDecimal("5")).build());
        supplyService.purchase(new DirectPurchaseRequest(oats.getId(), area.getId(), new BigDecimal("10"),
                new BigDecimal("18000")), auth(manager));
    }

    private User user(String email, RoleCode role) {
        return users.save(User.builder().role(roles.findByCode(role).orElseThrow()).fullName("Test " + role)
                .email(email).phone(String.format("09%08d", Math.abs(email.hashCode()) % 100_000_000)).passwordHash("x").emailVerified(true).build());
    }

    private AuthUser auth(User u) {
        return new AuthUser(u.getId(), u.getEmail(), u.getRole().getCode(), Set.of(), false, "t", Instant.now());
    }

    private DietPlanResponse activePlan(String morningKg) {
        DietPlanResponse plan = dietPlanService.propose(new SaveDietPlanRequest(horse.getId(),
                List.of(new DietItemRequest(Meal.MORNING, oats.getId(), new BigDecimal(morningKg)))), auth(trainer));
        return dietPlanService.approve(plan.id(), new ApproveDietPlanRequest(null, "OK"), auth(vet));
    }

    private CareTask feedingTask() {
        return careTasks.findByTaskDate(LocalDate.now()).stream()
                .filter(t -> t.getTaskType() == CareTaskType.FEEDING).findFirst().orElseThrow();
    }

    private List<String> titlesOf(User u) {
        return notifications.findByUser_IdOrderByIdDesc(u.getId(), PageRequest.of(0, 50)).stream()
                .map(Notification::getTitle).toList();
    }

    private BigDecimal stock() {
        return supplyService.bookQuantity(oats.getId(), area.getId());
    }

    private static HttpStatus statusOf(Throwable e) {
        return ((ApiException) e).getStatus();
    }

    @Test
    void returnedPlanCanBeEditedAndResubmitted() {
        DietPlanResponse plan = dietPlanService.propose(new SaveDietPlanRequest(horse.getId(),
                List.of(new DietItemRequest(Meal.MORNING, oats.getId(), new BigDecimal("2")))), auth(trainer));
        assertThat(titlesOf(vet)).contains("Khẩu phần mới chờ duyệt");

        DietPlanResponse returned = dietPlanService.returnPlan(plan.id(), "Giảm yến mạch", auth(vet));
        assertThat(returned.status()).isEqualTo(DietPlanStatus.RETURNED);
        assertThat(titlesOf(trainer)).contains("Khẩu phần bị trả lại");

        assertThatThrownBy(() -> dietPlanService.propose(new SaveDietPlanRequest(horse.getId(),
                List.of(new DietItemRequest(Meal.NOON, oats.getId(), BigDecimal.ONE))), auth(trainer)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));

        DietPlanResponse resent = dietPlanService.update(plan.id(), new SaveDietPlanRequest(horse.getId(),
                List.of(new DietItemRequest(Meal.MORNING, oats.getId(), new BigDecimal("1.5")))), auth(trainer));
        assertThat(resent.status()).isEqualTo(DietPlanStatus.PROPOSED);
        assertThat(resent.items()).singleElement().satisfies(i -> assertThat(i.quantity()).isEqualByComparingTo("1.5"));
    }

    @Test
    void approvedPlanWithFutureDateReplacesOldPlanOnThatDay() {
        DietPlanResponse first = activePlan("2");
        DietPlanResponse second = dietPlanService.propose(new SaveDietPlanRequest(horse.getId(),
                List.of(new DietItemRequest(Meal.EVENING, oats.getId(), new BigDecimal("3")))), auth(trainer));
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        assertThat(dietPlanService.approve(second.id(), new ApproveDietPlanRequest(tomorrow, null), auth(vet)).status())
                .isEqualTo(DietPlanStatus.APPROVED);
        assertThat(dietPlanService.findActive(horse.getId())).get().extracting(DietPlan::getId).isEqualTo(first.id());

        dietPlanService.activateDue(tomorrow);
        assertThat(dietPlanService.findActive(horse.getId())).get().extracting(DietPlan::getId).isEqualTo(second.id());
    }

    @Test
    void dietOnlyAcceptsFeedItems() {
        Supply tool = supplies.save(Supply.builder().code("F4-BRUSH").name("Bàn chải").category(SupplyCategory.TOOL)
                .unit("cái").unitPrice(BigDecimal.TEN).build());
        assertThatThrownBy(() -> dietPlanService.propose(new SaveDietPlanRequest(horse.getId(),
                List.of(new DietItemRequest(Meal.MORNING, tool.getId(), BigDecimal.ONE))), auth(trainer)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void newHorseGetsTodaysCleaningOnlyBeforeCleaningTimeAndOnlyOnce() {
        LocalDate day = LocalDate.now().plusDays(3);
        assertThat(careTaskService.addTodayCleaning(horse, day, java.time.LocalTime.of(9, 0))).isZero();
        assertThat(careTaskService.addTodayCleaning(horse, day, java.time.LocalTime.of(7, 0))).isEqualTo(1);
        assertThat(careTaskService.addTodayCleaning(horse, day, java.time.LocalTime.of(7, 0))).isZero();
        assertThat(careTasks.findByTaskDate(day)).filteredOn(t -> t.getHorse().getId().equals(horse.getId()))
                .singleElement().satisfies(t -> {
                    assertThat(t.getTaskType()).isEqualTo(CareTaskType.CLEANING);
                    assertThat(t.getGroom()).isEqualTo(groom);
                });
    }

    @Test
    void missingDietWarnsManagerAndTheHorsesTrainerUntilOneIsActive() {
        horse.setTrainer(trainer);
        horses.saveAndFlush(horse);
        careTaskService.generateFor(LocalDate.now());
        assertThat(titlesOf(manager)).contains("Có ngựa chưa có khẩu phần");
        assertThat(titlesOf(trainer)).contains("Ngựa của bạn chưa có khẩu phần");

        activePlan("2");
        careTaskService.generateFor(LocalDate.now().plusDays(1));
        assertThat(titlesOf(trainer)).filteredOn("Ngựa của bạn chưa có khẩu phần"::equals).hasSize(1);
    }

    @Test
    void generatesFeedingAndCleaningOnceForTheGroomOfTheStall() {
        activePlan("2");
        // Duyệt trước 06:00 thì bữa sáng đã có việc ngay, nên đếm tổng số việc thay vì số việc mới.
        careTaskService.generateFor(LocalDate.now());
        assertThat(careTaskService.generateFor(LocalDate.now())).isZero();
        assertThat(careTasks.findByTaskDate(LocalDate.now())).filteredOn(t -> t.getHorse().getId().equals(horse.getId()))
                .hasSize(2);

        List<CareTaskResponse> mine = careTaskService.myToday(auth(groom));
        assertThat(mine).extracting(CareTaskResponse::taskType)
                .containsExactlyInAnyOrder(CareTaskType.FEEDING, CareTaskType.CLEANING);
        assertThat(careTaskService.myToday(auth(otherGroom))).isEmpty();
    }

    private DietPlanResponse proposeThreeMeals(String kg) {
        return dietPlanService.propose(new SaveDietPlanRequest(horse.getId(), List.of(
                new DietItemRequest(Meal.MORNING, oats.getId(), new BigDecimal(kg)),
                new DietItemRequest(Meal.NOON, oats.getId(), new BigDecimal(kg)),
                new DietItemRequest(Meal.EVENING, oats.getId(), new BigDecimal(kg)))), auth(trainer));
    }

    private List<Meal> mealsWithTask(LocalDate date) {
        return careTasks.findByTaskDate(date).stream().filter(t -> t.getTaskType() == CareTaskType.FEEDING)
                .filter(t -> t.getHorse().getId().equals(horse.getId())).map(CareTask::getMeal).sorted().toList();
    }

    @Test
    void approvingForTodayCreatesTheRemainingMealsRightAway() {
        LocalDateTime before = LocalDateTime.now();
        dietPlanService.approve(proposeThreeMeals("2").id(), null, auth(vet));

        // Bữa nào chưa tới giờ lúc duyệt thì có việc ngay, giao cho Groom của ô.
        var expected = java.util.stream.Stream.of(Meal.values())
                .filter(m -> !settings.mealTime(m).isBefore(before.toLocalTime())).toList();
        assertThat(mealsWithTask(before.toLocalDate())).isEqualTo(expected);
        assertThat(careTasks.findByTaskDate(before.toLocalDate()))
                .allSatisfy(t -> assertThat(t.getGroom().getId()).isEqualTo(groom.getId()));
    }

    @Test
    void remainingMealsSkipPassedMealsAndNeverDuplicate() {
        // Dùng một ngày khác hôm nay để không lẫn việc mà approve vừa sinh theo giờ thật.
        LocalDate day = LocalDate.now().plusDays(3);
        dietPlanService.approve(proposeThreeMeals("2").id(), null, auth(vet));

        assertThat(careTaskService.addTodayMeals(horse.getId(), day, java.time.LocalTime.of(18, 0))).isZero();
        assertThat(careTaskService.addTodayMeals(horse.getId(), day, java.time.LocalTime.of(10, 0))).isEqualTo(2);
        assertThat(mealsWithTask(day)).containsExactly(Meal.NOON, Meal.EVENING);
        assertThat(careTaskService.addTodayMeals(horse.getId(), day, java.time.LocalTime.of(10, 0))).isZero();
    }

    @Test
    void newPlanReplacesOnlyTheMealsStillToCome() {
        LocalDate day = LocalDate.now().plusDays(3);
        var early = java.time.LocalTime.of(5, 0);
        dietPlanService.approve(proposeThreeMeals("2").id(), null, auth(vet));
        assertThat(careTaskService.addTodayMeals(horse.getId(), day, early)).isEqualTo(3);

        // Khẩu phần mới: đổi lượng bữa sáng và trưa, bỏ bữa tối; áp dụng lúc 10:00.
        DietPlanResponse next = dietPlanService.propose(new SaveDietPlanRequest(horse.getId(), List.of(
                new DietItemRequest(Meal.MORNING, oats.getId(), new BigDecimal("5")),
                new DietItemRequest(Meal.NOON, oats.getId(), new BigDecimal("3")))), auth(trainer));
        dietPlanService.approve(next.id(), null, auth(vet));
        assertThat(careTaskService.addTodayMeals(horse.getId(), day, java.time.LocalTime.of(10, 0))).isZero();
        careTasks.flush();

        assertThat(mealsWithTask(day)).containsExactly(Meal.MORNING, Meal.NOON);
        assertThat(plannedKg(day, Meal.MORNING)).isEqualByComparingTo("2"); // đã qua giờ: giữ khẩu phần cũ
        assertThat(plannedKg(day, Meal.NOON)).isEqualByComparingTo("3");
    }

    @Test
    void newPlanKeepsMealsAlreadyConfirmed() {
        LocalDate day = LocalDate.now().plusDays(3);
        var early = java.time.LocalTime.of(5, 0);
        dietPlanService.approve(proposeThreeMeals("2").id(), null, auth(vet));
        careTaskService.addTodayMeals(horse.getId(), day, early);
        careTasks.findByTaskDate(day).stream().filter(t -> t.getMeal() == Meal.NOON)
                .forEach(t -> t.setStatus(CareTaskStatus.DONE));
        careTasks.flush();

        dietPlanService.approve(proposeThreeMeals("4").id(), null, auth(vet));
        assertThat(careTaskService.addTodayMeals(horse.getId(), day, early)).isZero();
        careTasks.flush();

        assertThat(mealsWithTask(day)).containsExactly(Meal.MORNING, Meal.NOON, Meal.EVENING);
        assertThat(plannedKg(day, Meal.NOON)).isEqualByComparingTo("2");
        assertThat(plannedKg(day, Meal.EVENING)).isEqualByComparingTo("4");
    }

    private BigDecimal plannedKg(LocalDate date, Meal meal) {
        CareTask task = careTasks.findByTaskDate(date).stream().filter(t -> t.getHorse().getId().equals(horse.getId()))
                .filter(t -> t.getMeal() == meal).findFirst().orElseThrow();
        assertThat(task.getItems()).hasSize(1);
        return task.getItems().get(0).getPlannedQuantity();
    }

    @Test
    void approvingForALaterDayCreatesNoTaskToday() {
        dietPlanService.approve(proposeThreeMeals("2").id(),
                new ApproveDietPlanRequest(LocalDate.now().plusDays(1), null), auth(vet));
        assertThat(mealsWithTask(LocalDate.now())).isEmpty();
    }

    @Test
    void confirmTakesStockByActualQuantityAndChargesTheHorse() {
        activePlan("2");
        careTaskService.generateFor(LocalDate.now());
        Long taskId = feedingTask().getId();

        assertThatThrownBy(() -> careTaskService.confirm(taskId, new ConfirmCareTaskRequest(null, null, null, false),
                auth(otherGroom))).satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.FORBIDDEN));

        // 1,5 kg thay vì 2 kg: lệch 25% > 10% nên bắt buộc lý do.
        var items = List.of(new ConfirmCareItemRequest(oats.getId(), new BigDecimal("1.5")));
        assertThatThrownBy(() -> careTaskService.confirm(taskId, new ConfirmCareTaskRequest(items, null, null, false),
                auth(groom))).satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));

        CareTaskResponse done = careTaskService.confirm(taskId,
                new ConfirmCareTaskRequest(items, "Ngựa bỏ ăn", "Ăn chậm", false), auth(groom));
        assertThat(done.status()).isEqualTo(CareTaskStatus.DONE);
        assertThat(stock()).isEqualByComparingTo("8.5");

        var costs = costEntryService.monthly(horse.getId(), YearMonth.now(), auth(manager));
        assertThat(costs.total()).isEqualByComparingTo("30000");
        assertThat(costs.byCategory()).containsKey(CostCategory.FEED);
        // Thức ăn đã nằm trong gói nên chủ ngựa không thấy như khoản phải trả.
        var ownerCosts = costEntryService.monthly(horse.getId(), YearMonth.now(), auth(owner));
        assertThat(ownerCosts.total()).isEqualByComparingTo("0");
        assertThat(ownerCosts.entries()).isEmpty();
        assertThat(ownerCosts.byCategory()).isEmpty();

        assertThatThrownBy(() -> careTaskService.confirm(taskId, new ConfirmCareTaskRequest(null, null, null, false),
                auth(groom))).satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void ownerCannotSeeAnotherOwnersCosts() {
        User stranger = user("stranger@flow4.test", RoleCode.HORSE_OWNER);
        assertThatThrownBy(() -> costEntryService.monthly(horse.getId(), YearMonth.now(), auth(stranger)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void lowStockAlertsTheGroomAndManager() {
        activePlan("6");
        careTaskService.generateFor(LocalDate.now());
        careTaskService.confirm(feedingTask().getId(), new ConfirmCareTaskRequest(null, null, null, false), auth(groom));
        assertThat(stock()).isEqualByComparingTo("4");
        assertThat(titlesOf(groom)).contains("Sắp hết Yến mạch");
        assertThat(titlesOf(manager)).contains("Sắp hết Yến mạch");
    }

    @Test
    void feedingMayTakeStockBelowZeroButALossMayNot() {
        assertThatThrownBy(() -> supplyService.recordLoss(new RecordLossRequest(oats.getId(), area.getId(),
                new BigDecimal("11"), "Gõ nhầm"), auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
        assertThat(stock()).isEqualByComparingTo("10");

        // Kho cho phép âm (ngựa vẫn phải ăn) nhưng báo Club Manager kiểm kê.
        activePlan("11");
        careTaskService.generateFor(LocalDate.now());
        careTaskService.confirm(feedingTask().getId(), new ConfirmCareTaskRequest(null, null, null, false), auth(groom));
        assertThat(stock()).isEqualByComparingTo("-1");
        assertThat(titlesOf(manager)).contains("Kho bị lệch, cần kiểm kê");
    }

    @Test
    void stocktakeRejectsFeedInTheMedicineStoreButLetsAWrongRecordBeCleared() {
        Integer store = stallService.getMedicineStore().getId();
        assertThatThrownBy(() -> stockCountService.create(new CreateStockCountRequest(store, null,
                List.of(new StockCountItemRequest(oats.getId(), new BigDecimal("5"), "Nhầm kho"))), auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThat(stockCountService.create(new CreateStockCountRequest(store, null,
                List.of(new StockCountItemRequest(oats.getId(), BigDecimal.ZERO, null))), auth(manager)).items()).hasSize(1);
    }

    @Test
    void lowIntakeInTwoMealsInARowAlertsTheVetAndTheHorsesTrainer() {
        User otherTrainer = user("ht2@flow4.test", RoleCode.HEAD_TRAINER);
        horse.setTrainer(trainer);
        horses.saveAndFlush(horse);
        DietPlanResponse plan = dietPlanService.propose(new SaveDietPlanRequest(horse.getId(), List.of(
                new DietItemRequest(Meal.MORNING, oats.getId(), new BigDecimal("2")),
                new DietItemRequest(Meal.NOON, oats.getId(), new BigDecimal("2")))), auth(trainer));
        dietPlanService.approve(plan.id(), null, auth(vet));
        careTaskService.generateFor(LocalDate.now());
        var feedings = careTasks.findByTaskDate(LocalDate.now()).stream()
                .filter(t -> t.getTaskType() == CareTaskType.FEEDING)
                .sorted(java.util.Comparator.comparing(CareTask::getMeal)).toList();
        var little = List.of(new ConfirmCareItemRequest(oats.getId(), new BigDecimal("1")));

        careTaskService.confirm(feedings.get(0).getId(), new ConfirmCareTaskRequest(little, "Bỏ ăn", null, false), auth(groom));
        assertThat(titlesOf(vet)).doesNotContain("Ngựa Gió Bắc ăn ít");
        assertThat(titlesOf(trainer)).doesNotContain("Ngựa Gió Bắc ăn ít");
        careTaskService.confirm(feedings.get(1).getId(), new ConfirmCareTaskRequest(little, "Bỏ ăn", null, false), auth(groom));
        assertThat(titlesOf(vet)).contains("Ngựa Gió Bắc ăn ít");
        assertThat(titlesOf(trainer)).contains("Ngựa Gió Bắc ăn ít");
        assertThat(titlesOf(otherTrainer)).doesNotContain("Ngựa Gió Bắc ăn ít");
    }

    @Test
    void supplementsGoIntoTheDietButDoNotHideLowIntake() {
        Supply oil = supplies.save(Supply.builder().code("F4-OIL").name("Dầu hạt lanh").category(SupplyCategory.SUPPLEMENT)
                .unit("ml").unitPrice(new BigDecimal("100")).build());
        DietPlanResponse plan = dietPlanService.propose(new SaveDietPlanRequest(horse.getId(), List.of(
                new DietItemRequest(Meal.MORNING, oats.getId(), new BigDecimal("2")),
                new DietItemRequest(Meal.MORNING, oil.getId(), new BigDecimal("50")),
                new DietItemRequest(Meal.NOON, oats.getId(), new BigDecimal("2")),
                new DietItemRequest(Meal.NOON, oil.getId(), new BigDecimal("50")))), auth(trainer));
        dietPlanService.approve(plan.id(), null, auth(vet));
        careTaskService.generateFor(LocalDate.now());
        // Bỏ hết yến mạch nhưng uống đủ dầu: vẫn là ăn ít. Kho dầu chưa có hàng thì âm như thức ăn.
        var onlyOil = List.of(new ConfirmCareItemRequest(oats.getId(), BigDecimal.ZERO));
        careTasks.findByTaskDate(LocalDate.now()).stream().filter(t -> t.getTaskType() == CareTaskType.FEEDING)
                .sorted(java.util.Comparator.comparing(CareTask::getMeal)).toList()
                .forEach(t -> careTaskService.confirm(t.getId(),
                        new ConfirmCareTaskRequest(onlyOil, "Bỏ ăn", null, false), auth(groom)));
        assertThat(titlesOf(vet)).contains("Ngựa Gió Bắc ăn ít");
        assertThat(supplyService.bookQuantity(oil.getId(), area.getId())).isEqualByComparingTo("-100");
        assertThat(costEntryService.monthly(horse.getId(), YearMonth.now(), auth(manager)).total()).isEqualByComparingTo("10000");
    }

    @Test
    void abnormalSignsWithoutDutyVetAlertManager() {
        careTaskService.generateFor(LocalDate.now());
        CareTask cleaning = careTasks.findByTaskDate(LocalDate.now()).get(0);
        careTaskService.confirm(cleaning.getId(), new ConfirmCareTaskRequest(null, null, "Chân sau sưng", true), auth(groom));
        assertThat(titlesOf(vet)).isEmpty();
        assertThat(titlesOf(manager)).contains("Chưa có bác sĩ trực " + cleaning.getHorse().getName());
        var reports = incidents.list(auth(vet), IncidentStatus.OPEN, cleaning.getHorse().getId(), null, 0, 10);
        assertThat(reports.items()).hasSize(1);
        var report = reports.items().getFirst();
        assertThat(report.description()).contains("Chân sau sưng");
        assertThat(report.reportedById()).isEqualTo(groom.getId());
        assertThat(incidents.unread(auth(vet), 0, 10).items()).isEmpty();
        var morning = LocalDate.now().atTime(10, 0);
        org.mockito.Mockito.doReturn(morning).when(duty).now();
        vetShifts.save(new VetShift(vet, morning.toLocalDate(), ShiftType.MORNING));
        assertThat(incidents.acknowledge(auth(vet), report.id()).status()).isEqualTo("IN_PROGRESS");
    }

    @Test
    void overdueTaskIsRemindedOnceThenReassignedThenMissed() {
        activePlan("2");
        careTaskService.generateFor(LocalDate.now());
        LocalDateTime lateEvening = LocalDate.now().atTime(23, 0);

        assertThat(careTaskService.remindOverdue(lateEvening)).isEqualTo(2);
        assertThat(careTaskService.remindOverdue(lateEvening)).isZero();
        assertThat(titlesOf(groom)).contains("Việc chăm sóc quá hạn");

        CareTask task = feedingTask();
        careTaskService.reassign(task.getId(), new ReassignCareTaskRequest(otherGroom.getId()));
        assertThat(titlesOf(otherGroom)).contains("Bạn được giao thêm việc");
        assertThatThrownBy(() -> careTaskService.reassign(task.getId(), new ReassignCareTaskRequest(owner.getId())))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));

        assertThat(careTaskService.markMissed(LocalDate.now())).isEqualTo(2);
        assertThat(careTasks.findById(task.getId())).get().extracting(CareTask::getStatus)
                .isEqualTo(CareTaskStatus.MISSED);
    }

    @Test
    void groomOnlyConfirmsTodaysTasks() {
        activePlan("2");
        careTaskService.generateFor(LocalDate.now().plusDays(1));
        CareTask tomorrow = careTasks.findByTaskDate(LocalDate.now().plusDays(1)).get(0);
        assertThatThrownBy(() -> careTaskService.confirm(tomorrow.getId(),
                new ConfirmCareTaskRequest(null, null, null, false), auth(groom)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void supplyRequestAddsStockOnlyWhenReceived() {
        assertThatThrownBy(() -> supplyRequestService.submit(new SubmitSupplyRequest(oats.getId(), area.getId(),
                BigDecimal.TEN), auth(otherGroom))).satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.FORBIDDEN));

        SupplyRequestResponse r = supplyRequestService.submit(new SubmitSupplyRequest(oats.getId(), area.getId(),
                new BigDecimal("20")), auth(groom));
        assertThat(titlesOf(manager)).contains("Phiếu yêu cầu vật tư mới");
        assertThatThrownBy(() -> supplyRequestService.receive(r.id(), auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));

        supplyRequestService.approve(r.id(), auth(manager));
        assertThat(stock()).isEqualByComparingTo("10");
        assertThat(supplyRequestService.receive(r.id(), auth(manager)).status()).isEqualTo(SupplyRequestStatus.RECEIVED);
        assertThat(stock()).isEqualByComparingTo("30");
    }

    @Test
    void stocktakeNeedsReasonForDifferencesAndReportsHighLoss() {
        var noReason = new CreateStockCountRequest(area.getId(), null,
                List.of(new StockCountItemRequest(oats.getId(), new BigDecimal("9"), null)));
        assertThatThrownBy(() -> stockCountService.create(noReason, auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));

        var count = stockCountService.create(new CreateStockCountRequest(area.getId(), "Cuối tháng",
                List.of(new StockCountItemRequest(oats.getId(), new BigDecimal("9"), "Chuột ăn"))), auth(manager));
        assertThat(count.items()).singleElement().satisfies(l -> assertThat(l.difference()).isEqualByComparingTo("-1"));
        assertThat(stock()).isEqualByComparingTo("9");
        assertThat(titlesOf(manager)).anyMatch(t -> t.startsWith("Hao hụt vượt mức"));
    }
}
