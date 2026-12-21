package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.ConfirmCareItemRequest;
import com.rtms.dto.request.ConfirmCareTaskRequest;
import com.rtms.dto.request.CreateCareTaskRequest;
import com.rtms.dto.request.ReassignCareTaskRequest;
import com.rtms.dto.response.CareTaskResponse;
import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.repository.CareTaskRepository;
import com.rtms.repository.PrescriptionRepository;
import com.rtms.repository.UserRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/** Việc chăm sóc hằng ngày: sinh việc, Groom xác nhận, nhắc quá hạn, bỏ lỡ (BR-26, BR-27, BR-45). */
@Slf4j
@Service
@RequiredArgsConstructor
public class CareTaskService {

    static final String SOURCE = "CARE_TASK";
    private static final String LINK_GROOM = "/groom/care-tasks";
    private static final String LINK_MANAGER = "/manager/care-tasks";
    private static final Set<CareTaskType> EXTRA_TYPES = EnumSet.of(CareTaskType.BATHING, CareTaskType.ICE_SOAK);

    private final CareTaskRepository careTaskRepository;
    private final UserRepository userRepository;
    private final HorseService horseService;
    private final DietPlanService dietPlanService;
    private final SupplyService supplyService;
    private final StallService stallService;
    private final CostEntryService costEntryService;
    private final NotificationService notificationService;
    private final IncidentService incidents;
    private final CareTaskSettings settings;
    private final PrescriptionRepository prescriptionRepository;

    // ---------- Sinh việc (00:05) ----------

    /**
     * Sinh việc của một ngày cho mọi ngựa đang ở trung tâm: một việc cho ăn mỗi bữa của khẩu phần đang áp dụng
     * và một việc dọn chuồng. Chạy lại nhiều lần không tạo trùng. Trả về số việc mới.
     * Cùng với mỗi liều của đơn thuốc còn hiệu lực thành một việc cho thuốc (BR-26).
     */
    @Transactional
    public int generateFor(LocalDate date) {
        dietPlanService.activateDue(date);
        Set<String> existing = careTaskRepository.findByTaskDate(date).stream().map(CareTaskService::key)
                .collect(Collectors.toSet());
        int created = 0;
        List<String> horsesWithoutGroom = new ArrayList<>();
        List<Horse> horsesWithoutDiet = new ArrayList<>();
        Map<Long, DietPlan> activePlans = dietPlanService.activeByHorse();
        for (Horse horse : horseService.activeInStalls()) {
            User groom = GroomAssignmentService.currentGroom(horse, date);
            if (groom == null) horsesWithoutGroom.add(horse.getName() + " (ô " + horse.getStall().getCode() + ")");

            Optional<DietPlan> plan = Optional.ofNullable(activePlans.get(horse.getId()));
            if (plan.isPresent()) created += createMealTasks(plan.get(), horse, groom, date, null, existing);
            else horsesWithoutDiet.add(horse);
            created += createCleaningTask(horse, groom, date, existing);
        }
        Map<Long, Horse> inStalls = horseService.activeInStalls().stream()
                .collect(Collectors.toMap(Horse::getId, h -> h, (a, b) -> a));
        for (Prescription p : prescriptionRepository.findActiveOn(date)) {
            Horse horse = inStalls.get(p.getRecord().getHorse().getId());
            if (horse != null) created += createDoseTasks(p, horse, date, null, existing);
        }
        if (!horsesWithoutGroom.isEmpty()) {
            notificationService.notifyRole(RoleCode.CLUB_MANAGER, "Có ô chuồng chưa có người chăm ngựa",
                    "Việc chăm sóc ngày " + CareAccess.date(date) + " của các ngựa sau chưa có người nhận: "
                            + String.join(", ", horsesWithoutGroom) + ". Vui lòng giao việc.", LINK_MANAGER);
        }
        warnMissingDiets(horsesWithoutDiet);
        log.info("Generated {} care tasks for {}", created, date);
        return created;
    }

    private int createCleaningTask(Horse horse, User groom, LocalDate date, Set<String> existing) {
        if (existing.contains(key(horse.getId(), CareTaskType.CLEANING, null, null))) return 0;
        CareTask t = newTask(horse, groom, CareTaskType.CLEANING, date);
        t.setDueTime(settings.cleaningTime());
        careTaskRepository.save(t);
        return 1;
    }

    /** Ngựa trong chuồng chưa có khẩu phần thì không có việc cho ăn: báo quản lý và nhắc HLV phụ trách. */
    private void warnMissingDiets(List<Horse> missing) {
        if (missing.isEmpty()) return;
        notificationService.notifyRole(RoleCode.CLUB_MANAGER, "Có ngựa chưa có khẩu phần",
                "Các ngựa sau chưa có khẩu phần đang áp dụng nên chưa có việc cho ăn: " + names(missing)
                        + ". HLV trưởng cần đề xuất và bác sĩ cần duyệt khẩu phần.", LINK_MANAGER);
        missing.stream().filter(h -> h.getTrainer() != null).collect(Collectors.groupingBy(h -> h.getTrainer().getId()))
                .values().forEach(horses -> notificationService.notify(horses.getFirst().getTrainer(),
                        "Ngựa của bạn chưa có khẩu phần", "Cần đề xuất khẩu phần hoặc theo dõi việc duyệt cho: "
                                + names(horses) + ".", DietPlanService.LINK_PROPOSE));
    }

    private static String names(List<Horse> horses) {
        return horses.stream().map(Horse::getName).collect(Collectors.joining(", "));
    }

    @EventListener
    @Transactional
    public void onCareStartsToday(CareStartsToday event) {
        addTodayCleaning(event.horse(), LocalDate.now(), java.time.LocalTime.now());
    }

    /** Ngựa vào chuồng trước giờ dọn thì hôm nay có việc dọn chuồng. Trả về số việc mới. */
    int addTodayCleaning(Horse horse, LocalDate today, java.time.LocalTime now) {
        if (horse.getStall() == null || horse.getLifeStatus() != LifeStatus.ACTIVE
                || settings.cleaningTime().isBefore(now)) return 0;
        Set<String> existing = careTaskRepository.findByTaskDate(today).stream().map(CareTaskService::key)
                .collect(Collectors.toSet());
        return createCleaningTask(horse, GroomAssignmentService.currentGroom(horse, today), today, existing);
    }

    @Transactional(readOnly = true)
    public boolean hasTasks(LocalDate date) {
        return careTaskRepository.existsByTaskDate(date);
    }

    private CareTask newTask(Horse horse, User groom, CareTaskType type, LocalDate date) {
        return CareTask.builder().horse(horse).groom(groom).taskType(type).taskDate(date)
                .status(CareTaskStatus.PENDING).build();
    }

    /** Khẩu phần vừa duyệt, áp dụng hôm nay: các bữa chưa tới giờ thành việc cho Groom ngay, không chờ 00:05. */
    @EventListener
    @Transactional
    public void onDietPlanActivated(DietPlanActivated event) {
        addTodayMeals(event.horseId(), LocalDate.now(), java.time.LocalTime.now());
    }

    /**
     * Các bữa chưa tới giờ theo khẩu phần mới: bữa chưa có việc thì tạo, bữa đã sinh việc theo khẩu phần cũ thì đổi món,
     * bữa khẩu phần mới không còn thì bỏ. Bữa đã qua giờ hoặc đã xác nhận giữ nguyên. Trả về số việc mới.
     */
    int addTodayMeals(Long horseId, LocalDate today, java.time.LocalTime now) {
        DietPlan plan = dietPlanService.findActive(horseId).orElse(null);
        if (plan == null) return 0;
        Horse horse = plan.getHorse();
        if (horse.getStall() == null || horse.getLifeStatus() != LifeStatus.ACTIVE) return 0;
        replaceRemainingMeals(plan, today, now);
        Set<String> existing = careTaskRepository.findByTaskDate(today).stream().map(CareTaskService::key)
                .collect(Collectors.toSet());
        return createMealTasks(plan, horse, GroomAssignmentService.currentGroom(horse, today), today, now, existing);
    }

    private void replaceRemainingMeals(DietPlan plan, LocalDate today, java.time.LocalTime now) {
        for (CareTask t : careTaskRepository.findPendingMealsForUpdate(plan.getHorse().getId(), today)) {
            if (t.getDueTime() == null || t.getDueTime().isBefore(now)) continue;
            List<DietItem> meal = plan.getItems().stream().filter(i -> i.getMeal() == t.getMeal()).toList();
            if (meal.isEmpty()) {
                careTaskRepository.delete(t);
                continue;
            }
            t.getItems().clear();
            addMealItems(t, meal);
        }
    }

    private static void addMealItems(CareTask t, List<DietItem> meal) {
        meal.forEach(i -> t.getItems().add(CareTaskItem.builder().careTask(t)
                .supply(i.getSupply()).plannedQuantity(i.getQuantity()).build()));
    }

    /** Một việc cho ăn cho mỗi bữa của khẩu phần; notBefore: bỏ các bữa đã qua giờ (khẩu phần duyệt giữa ngày). */
    private int createMealTasks(DietPlan plan, Horse horse, User groom, LocalDate date, java.time.LocalTime notBefore,
                                Set<String> existing) {
        Map<Meal, List<DietItem>> byMeal = new EnumMap<>(Meal.class);
        plan.getItems().forEach(i -> byMeal.computeIfAbsent(i.getMeal(), m -> new ArrayList<>()).add(i));
        int created = 0;
        for (var e : byMeal.entrySet()) {
            java.time.LocalTime due = settings.mealTime(e.getKey());
            if (notBefore != null && due.isBefore(notBefore)) continue;
            if (existing.contains(key(horse.getId(), CareTaskType.FEEDING, e.getKey(), null))) continue;
            CareTask t = newTask(horse, groom, CareTaskType.FEEDING, date);
            t.setMeal(e.getKey());
            t.setDueTime(due);
            addMealItems(t, e.getValue());
            careTaskRepository.save(t);
            created++;
        }
        return created;
    }

    /** Đơn vừa kê: các liều còn lại của hôm nay thành việc cho Groom ngay, không chờ 00:05. */
    @Transactional
    public int addTodayDoses(Prescription p) {
        LocalDate today = LocalDate.now();
        Horse horse = p.getRecord().getHorse();
        if (p.getDosesPerDay() == null || horse.getStall() == null || horse.getLifeStatus() != LifeStatus.ACTIVE
                || today.isBefore(p.getStartDate()) || today.isAfter(p.getEndDate())) {
            return 0;
        }
        Set<String> existing = careTaskRepository.findByTaskDate(today).stream().map(CareTaskService::key)
                .collect(Collectors.toSet());
        int created = createDoseTasks(p, horse, today, java.time.LocalTime.now(), existing);
        User doseGroom = GroomAssignmentService.currentGroom(horse, today);
        if (created > 0 && doseGroom != null) {
            notificationService.notify(doseGroom, "Việc cho thuốc mới",
                    "Ngựa " + horse.getName() + ": " + p.getSupply().getName() + " " + CareAccess.qty(p.getDoseQuantity())
                            + " " + p.getSupply().getUnit() + ", " + created + " liều hôm nay.", LINK_GROOM);
        }
        return created;
    }

    /** Một việc cho thuốc cho mỗi liều trong ngày; notBefore: bỏ các liều đã qua giờ (đơn kê giữa ngày). */
    private int createDoseTasks(Prescription p, Horse horse, LocalDate date, java.time.LocalTime notBefore,
                                Set<String> existing) {
        int created = 0;
        List<java.time.LocalTime> times = doseTimes(p.getDosesPerDay());
        for (int slot = 0; slot < times.size(); slot++) {
            java.time.LocalTime due = times.get(slot);
            if (notBefore != null && due.isBefore(notBefore)) continue;
            if (!inCourse(p, date, slot)) continue;
            String k = medicationKey(horse.getId(), p.getId(), due);
            if (!existing.add(k)) continue;
            CareTask t = newTask(horse, GroomAssignmentService.currentGroom(horse, date), CareTaskType.MEDICATION, date);
            t.setDueTime(due);
            t.setPrescriptionId(p.getId());
            t.getItems().add(CareTaskItem.builder().careTask(t).supply(p.getSupply())
                    .plannedQuantity(p.getDoseQuantity()).build());
            careTaskRepository.save(t);
            created++;
        }
        return created;
    }

/**
     * Liều thứ slot của ngày date có thuộc đợt thuốc không: đợt có đúng dosesPerDay x durationDays liều,
     * bắt đầu từ giờ uống đầu tiên sau lúc kê (các giờ đã qua của ngày kê dời sang cuối đợt).
     */
    static boolean inCourse(Prescription p, LocalDate date, int slot) {
        int perDay = p.getDosesPerDay();
        long index = java.time.temporal.ChronoUnit.DAYS.between(p.getStartDate(), date) * perDay + slot
                - (p.getSkippedDoses() == null ? 0 : p.getSkippedDoses());
        return index >= 0 && index < (long) perDay * p.getDurationDays();
    }

    /** Giờ uống đã qua của ngày kê đơn (đơn kê hôm nay lúc now), để dời sang cuối đợt. */
    public static int passedDoses(int perDay, java.time.LocalTime now) {
        return (int) doseTimes(perDay).stream().filter(t -> t.isBefore(now)).count();
    }

    /** Ngày uống liều cuối khi đợt có perDay x days liều và skipped giờ đầu bị dời. */
    public static LocalDate lastDoseDate(LocalDate start, int perDay, int days, int skipped) {
        return start.plusDays(((long) perDay * days - 1 + skipped) / perDay);
    }

    /** Giờ uống theo số liều mỗi ngày. */
    public static List<java.time.LocalTime> doseTimes(int perDay) {
        return switch (perDay) {
            case 1 -> List.of(java.time.LocalTime.of(8, 0));
            case 2 -> List.of(java.time.LocalTime.of(8, 0), java.time.LocalTime.of(20, 0));
            case 3 -> List.of(java.time.LocalTime.of(8, 0), java.time.LocalTime.of(14, 0), java.time.LocalTime.of(20, 0));
            default -> List.of(java.time.LocalTime.of(6, 0), java.time.LocalTime.of(12, 0),
                    java.time.LocalTime.of(18, 0), java.time.LocalTime.of(22, 0));
        };
    }

    private static String medicationKey(Long horseId, Long prescriptionId, java.time.LocalTime due) {
        return horseId + "|MEDICATION|" + prescriptionId + "|" + due;
    }

    private static String key(CareTask t) {
        if (t.getTaskType() == CareTaskType.MEDICATION && t.getPrescriptionId() != null) {
            return medicationKey(t.getHorse().getId(), t.getPrescriptionId(), t.getDueTime());
        }
        return key(t.getHorse().getId(), t.getTaskType(), t.getMeal(), t.getPrescriptionId());
    }

    private static String key(Long horseId, CareTaskType type, Meal meal, Long prescriptionId) {
        return horseId + "|" + type + "|" + meal + "|" + prescriptionId;
    }

    // ---------- Xem ----------

    /** Việc hôm nay của Groom đang đăng nhập, việc quá hạn lên đầu. */
    @Transactional(readOnly = true)
    public List<CareTaskResponse> myToday(AuthUser user) {
        LocalDateTime now = LocalDateTime.now();
        return careTaskRepository.findOfDay(now.toLocalDate(), user.id(), null).stream()
                .map(t -> CareTaskResponse.from(t, now))
                .sorted(Comparator.comparing(CareTaskResponse::overdue).reversed()
                        .thenComparing(r -> r.status() != CareTaskStatus.PENDING))
                .toList();
    }

    /** Việc của một ngày (Club Manager, Head Trainer, Vet). */
    @Transactional(readOnly = true)
    public List<CareTaskResponse> ofDay(LocalDate date, Long groomId, CareTaskStatus status, boolean overdueOnly) {
        LocalDateTime now = LocalDateTime.now();
        return careTaskRepository.findOfDay(date == null ? now.toLocalDate() : date, groomId, status).stream()
                .map(t -> CareTaskResponse.from(t, now)).filter(r -> !overdueOnly || r.overdue()).toList();
    }

    /** Nhật ký chăm sóc của ngựa (chủ ngựa chỉ xem ngựa của mình). Mặc định 30 ngày gần nhất. */
    @Transactional(readOnly = true)
    public PageResponse<CareTaskResponse> careLog(Long horseId, LocalDate from, LocalDate to, int page, int size,
                                                  AuthUser user) {
        Horse horse = horseService.getById(horseId);
        CareAccess.checkCanViewHorse(horse, user);
        LocalDate end = to == null ? LocalDate.now() : to;
        LocalDate start = from == null ? end.minusDays(30) : from;
        if (start.isAfter(end)) throw ApiException.badRequest("Ngày bắt đầu phải trước ngày kết thúc.");
        LocalDateTime now = LocalDateTime.now();
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        return PageResponse.of(careTaskRepository.findLog(horseId, start, end, pageable),
                t -> CareTaskResponse.from(t, now));
    }

    // ---------- Việc phụ ----------

    @Transactional
    public CareTaskResponse createExtra(CreateCareTaskRequest req, AuthUser user) {
        if (!EXTRA_TYPES.contains(req.taskType())) {
            throw ApiException.badRequest("Chỉ thêm được việc tắm ngựa hoặc ngâm đá.");
        }
        if (req.taskDate().isBefore(LocalDate.now())) {
            throw ApiException.badRequest("Ngày làm việc không được ở quá khứ.");
        }
        Horse horse = horseService.getById(req.horseId());
        if (horse.getLifeStatus() != LifeStatus.ACTIVE || horse.getStall() == null) {
            throw ApiException.badRequest("Ngựa " + horse.getName() + " không còn được chăm sóc tại trung tâm.");
        }
        User groom = GroomAssignmentService.currentGroom(horse, req.taskDate());
        CareTask t = newTask(horse, groom, req.taskType(), req.taskDate());
        t.setDueTime(req.dueTime());
        t.setGroomNote(CareAccess.isBlank(req.note()) ? null : req.note().trim());
        t.setCreatedBy(userRepository.getReferenceById(user.id()));
        careTaskRepository.save(t);
        if (groom != null) {
            notificationService.notify(groom, "Việc mới: " + req.taskType().getDisplayName().toLowerCase(),
                    req.taskType().getDisplayName() + " cho ngựa " + horse.getName() + " ngày "
                            + CareAccess.date(req.taskDate()) + ".", LINK_GROOM);
        }
        return CareTaskResponse.from(t, LocalDateTime.now());
    }

    // ---------- Xác nhận ----------

    @Transactional
    public CareTaskResponse confirm(Long id, ConfirmCareTaskRequest req, AuthUser user) {
        CareTask t = careTaskRepository.findForUpdate(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy việc chăm sóc."));
        if (t.getGroom() == null || !t.getGroom().getId().equals(user.id())) {
            throw ApiException.forbidden("Việc này không được giao cho bạn.");
        }
        if (t.getStatus() == CareTaskStatus.DONE) throw ApiException.conflict("Việc này đã được xác nhận.");
        if (t.getStatus() == CareTaskStatus.MISSED) {
            throw ApiException.conflict("Việc này đã qua ngày và bị đánh dấu bỏ lỡ.");
        }
        LocalDate today = LocalDate.now();
        if (!t.getTaskDate().isEqual(today)) {
            throw ApiException.badRequest("Chỉ xác nhận được việc của ngày hôm nay.");
        }
        Horse horse = t.getHorse();
        User groom = userRepository.getReferenceById(user.id());
        String reason = CareAccess.isBlank(req.varianceReason()) ? null : req.varianceReason().trim();

        if (!t.getItems().isEmpty()) {
            applyActualQuantities(t, req.items(), reason);
            // Thuốc theo đơn đã được trừ kho và tính chi phí lúc kê đơn (PrescriptionService), không trừ lần nữa.
            if (t.getPrescriptionId() == null) consumeStock(t, horse, groom, today);
        }
        t.setStatus(CareTaskStatus.DONE);
        t.setDoneAt(LocalDateTime.now());
        t.setVarianceReason(reason);
        if (!CareAccess.isBlank(req.note())) t.setGroomNote(req.note().trim());

        if (t.getTaskType() == CareTaskType.FEEDING) checkLowIntake(horse);
        if (req.abnormal()) incidents.reportAbnormalTask(t);
        return CareTaskResponse.from(t, LocalDateTime.now());
    }

    /** Ghi lượng thực tế; món không nhập coi như cho đúng khẩu phần. Lệch quá ngưỡng phải có lý do (BR-45). */
    private void applyActualQuantities(CareTask t, List<ConfirmCareItemRequest> given, String reason) {
        Map<Integer, BigDecimal> actualBySupply = new HashMap<>();
        if (given != null) {
            for (ConfirmCareItemRequest g : given) {
                if (actualBySupply.put(g.supplyId(), g.actualQuantity()) != null) {
                    throw ApiException.badRequest("Một món bị nhập hai lần.");
                }
            }
        }
        Set<Integer> taskSupplies = t.getItems().stream().map(i -> i.getSupply().getId()).collect(Collectors.toSet());
        if (!taskSupplies.containsAll(actualBySupply.keySet())) {
            throw ApiException.badRequest("Có món không thuộc việc này.");
        }
        BigDecimal limitPct = BigDecimal.valueOf(settings.varianceReasonPct());
        boolean bigVariance = false;
        for (CareTaskItem item : t.getItems()) {
            BigDecimal actual = actualBySupply.getOrDefault(item.getSupply().getId(), item.getPlannedQuantity());
            item.setActualQuantity(actual);
            BigDecimal planned = item.getPlannedQuantity();
            if (planned.signum() > 0) {
                BigDecimal pct = actual.subtract(planned).abs().multiply(BigDecimal.valueOf(100))
                        .divide(planned, 2, RoundingMode.HALF_UP);
                if (pct.compareTo(limitPct) > 0) bigVariance = true;
            }
        }
        if (bigVariance && reason == null) {
            throw ApiException.badRequest("Lượng thực tế lệch hơn " + settings.varianceReasonPct()
                    + "% so với khẩu phần. Vui lòng ghi lý do (ngựa bỏ ăn, đổ vãi, hết hàng...).");
        }
    }

    /** Trừ kho theo lượng thực tế và ghi chi phí cho ngựa theo đơn giá lúc đó (BR-27, BR-31). */
    private void consumeStock(CareTask t, Horse horse, User groom, LocalDate today) {
        if (horse.getStall() == null) {
            throw ApiException.conflict("Ngựa " + horse.getName() + " không còn ô chuồng.");
        }
        boolean medication = t.getTaskType() == CareTaskType.MEDICATION;
        StableArea area = medication ? stallService.getMedicineStore() : horse.getStall().getArea();
        SupplyTxType txType = medication ? SupplyTxType.PRESCRIPTION : SupplyTxType.FEEDING;
        CostCategory category = medication ? CostCategory.MEDICAL : CostCategory.FEED;
        String what = t.getTaskType().getDisplayName() + (t.getMeal() == null ? "" : " " + t.getMeal().getDisplayName().toLowerCase());
        for (CareTaskItem item : t.getItems()) {
            BigDecimal actual = item.getActualQuantity();
            if (actual == null || actual.signum() == 0) continue;
            Supply supply = item.getSupply();
            supplyService.move(supply, area, actual.negate(), txType, horse, groom, supply.getUnitPrice(),
                    SOURCE, t.getId(), what);
            BigDecimal amount = actual.multiply(supply.getUnitPrice()).setScale(0, RoundingMode.HALF_UP);
            costEntryService.record(horse, category, amount, SOURCE, t.getId(),
                    what + ": " + supply.getName() + " " + CareAccess.qty(actual) + " " + supply.getUnit(), today);
        }
    }

    /** Ngựa ăn dưới ngưỡng trong N bữa liên tiếp thì báo Vet khám (BR-45) và HLV phụ trách xem lại khẩu phần. */
    private void checkLowIntake(Horse horse) {
        int meals = settings.lowIntakeMeals();
        List<CareTask> latest = careTaskRepository.findLatestDone(horse.getId(), CareTaskType.FEEDING,
                PageRequest.of(0, meals));
        if (latest.size() < meals || !latest.stream().allMatch(this::isLowIntake)) return;
        String title = "Ngựa " + horse.getName() + " ăn ít";
        String content = "Ngựa " + horse.getName() + " ăn dưới " + settings.lowIntakePct() + "% khẩu phần trong " + meals
                + " bữa liên tiếp. ";
        notificationService.notifyRole(RoleCode.VETERINARIAN, title, content + "Vui lòng kiểm tra sức khỏe của ngựa.",
                "/horses/" + horse.getId());
        if (horse.getTrainer() != null) {
            notificationService.notify(horse.getTrainer(), title, content
                    + "Bác sĩ đã được báo. Vui lòng xem lại khẩu phần và lịch tập.", "/training/care?horse=" + horse.getId());
        }
    }

    /** Chỉ tính thức ăn chính: thực phẩm bổ sung khác đơn vị (gói, ml) nên không cộng chung. */
    private boolean isLowIntake(CareTask t) {
        BigDecimal planned = BigDecimal.ZERO;
        BigDecimal actual = BigDecimal.ZERO;
        for (CareTaskItem i : t.getItems()) {
            if (i.getSupply().getCategory() != SupplyCategory.FEED) continue;
            planned = planned.add(i.getPlannedQuantity());
            actual = actual.add(i.getActualQuantity() == null ? BigDecimal.ZERO : i.getActualQuantity());
        }
        return planned.signum() > 0 && actual.multiply(BigDecimal.valueOf(100))
                .compareTo(planned.multiply(BigDecimal.valueOf(settings.lowIntakePct()))) < 0;
    }

    // ---------- Giao lại ----------

    @Transactional
    public CareTaskResponse reassign(Long id, ReassignCareTaskRequest req) {
        CareTask t = careTaskRepository.findForUpdate(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy việc chăm sóc."));
        if (t.getStatus() != CareTaskStatus.PENDING || t.getTaskDate().isBefore(LocalDate.now())) {
            throw ApiException.conflict("Chỉ giao lại được việc chưa làm của hôm nay hoặc những ngày tới.");
        }
        User groom = userRepository.findById(req.groomId())
                .orElseThrow(() -> ApiException.badRequest("Không tìm thấy người chăm ngựa."));
        if (!groom.isActive() || groom.getRole().getCode() != RoleCode.GROOM) {
            throw ApiException.badRequest(groom.getFullName() + " không phải người chăm ngựa đang làm việc.");
        }
        User old = t.getGroom();
        if (old != null && old.getId().equals(groom.getId())) {
            throw ApiException.badRequest("Việc này đã giao cho " + groom.getFullName() + ".");
        }
        t.setGroom(groom);
        String what = describe(t);
        notificationService.notify(groom, "Bạn được giao thêm việc", what, LINK_GROOM);
        if (old != null) {
            notificationService.notify(old, "Việc đã được giao cho người khác", what + " đã giao cho "
                    + groom.getFullName() + ".", LINK_GROOM);
        }
        return CareTaskResponse.from(t, LocalDateTime.now());
    }

    // ---------- Bàn giao khi vô hiệu hoá tài khoản ----------

    /** Việc chưa làm của Groom từ ngày from trở đi. */
    @Transactional(readOnly = true)
    public List<CareTask> pendingOfGroomFrom(Long groomId, LocalDate from) {
        return careTaskRepository.findByGroom_IdAndStatusAndTaskDateGreaterThanEqual(groomId, CareTaskStatus.PENDING, from);
    }

    /** Chuyển việc chưa làm từ ngày from của Groom cũ sang Groom mới. Trả về số việc. */
    @Transactional
    public int handOverPending(Long fromGroomId, User to, LocalDate from) {
        List<CareTask> tasks = pendingOfGroomFrom(fromGroomId, from);
        tasks.forEach(t -> t.setGroom(to));
        return tasks.size();
    }

    // ---------- Job nền ----------

    /** Việc quá giờ cho phép mà chưa làm: nhắc Groom, báo Club Manager một lần (BR-26). Trả về số việc. */
    @Transactional
    public int remindOverdue(LocalDateTime now) {
        int minutes = settings.overdueMinutes();
        List<CareTask> overdue = careTaskRepository.findOverdueNotReminded(now.toLocalDate(), now.toLocalTime())
                .stream().filter(t -> t.getTaskDate().isBefore(now.toLocalDate())
                        || LocalDateTime.of(t.getTaskDate(), t.getDueTime()).plusMinutes(minutes).isBefore(now))
                .toList();
        if (overdue.isEmpty()) return 0;
        for (CareTask t : overdue) {
            t.setRemindedAt(now);
            if (t.getGroom() != null) {
                notificationService.notify(t.getGroom(), "Việc chăm sóc quá hạn",
                        describe(t) + " đã quá giờ. Vui lòng làm và xác nhận.", LINK_GROOM);
            }
        }
        notificationService.notifyRole(RoleCode.CLUB_MANAGER, "Có " + overdue.size() + " việc chăm sóc quá hạn",
                summary(overdue) + ". Bạn có thể nhắc hoặc giao lại cho người khác.", LINK_MANAGER + "?overdue=true");
        return overdue.size();
    }

    /** Việc chưa làm đến hết ngày thì chuyển Bỏ lỡ và báo Club Manager. */
    @Transactional
    public int markMissed(LocalDate upTo) {
        List<CareTask> tasks = careTaskRepository.findByStatusAndTaskDateLessThanEqual(CareTaskStatus.PENDING, upTo);
        if (tasks.isEmpty()) return 0;
        tasks.forEach(t -> t.setStatus(CareTaskStatus.MISSED));
        notificationService.notifyRole(RoleCode.CLUB_MANAGER, tasks.size() + " việc chăm sóc bị bỏ lỡ",
                summary(tasks) + ".", LINK_MANAGER + "?status=MISSED");
        return tasks.size();
    }

    /** Ngựa rời trung tâm: xoá việc chưa làm từ hôm nay trở đi. */
    @Transactional
    public void cancelForDeparture(Horse horse) {
        careTaskRepository.deleteAll(careTaskRepository.findByHorse_IdAndStatusAndTaskDateGreaterThanEqual(
                horse.getId(), CareTaskStatus.PENDING, LocalDate.now()));
    }

    private String describe(CareTask t) {
        return t.getTaskType().getDisplayName()
                + (t.getMeal() == null ? "" : " (" + t.getMeal().getDisplayName().toLowerCase() + ")")
                + " cho ngựa " + t.getHorse().getName() + " ngày " + CareAccess.date(t.getTaskDate());
    }

    private String summary(List<CareTask> tasks) {
        String head = tasks.stream().limit(5).map(t -> t.getHorse().getName() + " - "
                + t.getTaskType().getDisplayName().toLowerCase()
                + (t.getGroom() == null ? "" : " (" + t.getGroom().getFullName() + ")"))
                .collect(Collectors.joining("; "));
        return tasks.size() > 5 ? head + " và " + (tasks.size() - 5) + " việc khác" : head;
    }
}
