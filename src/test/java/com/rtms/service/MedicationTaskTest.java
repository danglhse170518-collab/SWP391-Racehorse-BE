package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.ConfirmCareTaskRequest;
import com.rtms.dto.request.DirectPurchaseRequest;
import com.rtms.dto.request.TreatmentExamRequest;
import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** BR-21, BR-26: mỗi liều của đơn thuốc thành một việc cho thuốc của Groom ô chuồng; không trừ kho hai lần. */
@SpringBootTest
@Transactional
class MedicationTaskTest {

    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired StableAreaRepository areas;
    @Autowired StallRepository stalls;
    @Autowired HorseRepository horses;
    @Autowired SupplyRepository supplies;
    @Autowired MedicalRecordRepository records;
    @Autowired PrescriptionRepository prescriptions;
    @Autowired CareTaskRepository careTasks;
    @Autowired CareTaskService careTaskService;
    @Autowired PrescriptionService prescriptionService;
    @Autowired SupplyService supplyService;
    @Autowired StallService stallService;
    @Autowired HorseService horseService;

    User vet, groom, manager, owner;
    Horse horse;
    Supply medicine;
    StableArea store;

    @BeforeEach
    void setUp() {
        vet = user("vet@med.test", RoleCode.VETERINARIAN);
        groom = user("groom@med.test", RoleCode.GROOM);
        manager = user("cm@med.test", RoleCode.CLUB_MANAGER);
        owner = user("owner@med.test", RoleCode.HORSE_OWNER);
        StableArea area = areas.save(StableArea.builder().name("Khu MED").build());
        Stall stall = stalls.save(Stall.builder().area(area).code("MED-01").groom(groom).build());
        horse = horses.save(Horse.builder().code("HMED01").name("Thuốc Test").photoUrl("/h.jpg").sex(HorseSex.MALE)
                .owner(owner).stall(stall).lifeStatus(LifeStatus.ACTIVE).build());
        medicine = supplies.save(Supply.builder().code("MED-PEN").name("Penicillin").category(SupplyCategory.MEDICINE)
                .unit("ml").unitPrice(new BigDecimal("1000")).minLevel(BigDecimal.ZERO).build());
        store = stallService.getMedicineStore();
        supplyService.purchase(new DirectPurchaseRequest(medicine.getId(), store.getId(), new BigDecimal("100"),
                new BigDecimal("1000")), auth(manager));
    }

    private User user(String email, RoleCode role) {
        return users.save(User.builder().role(roles.findByCode(role).orElseThrow()).fullName("Test " + role)
                .email(email).phone(String.format("078%07d", Math.abs(email.hashCode()) % 10_000_000))
                .passwordHash("x").emailVerified(true).build());
    }

    private static AuthUser auth(User u) {
        return new AuthUser(u.getId(), u.getEmail(), u.getRole().getCode(), Set.of(), false, "t", Instant.now());
    }

    private Prescription prescription(LocalDate start, int days, int perDay, String dose) {
        MedicalRecord exam = records.save(MedicalRecord.builder().horse(horse).vet(vet).examType(ExamType.INCIDENT)
                .examDate(start.atTime(9, 0)).build());
        return prescriptions.save(Prescription.builder().record(exam).supply(medicine)
                .quantity(new BigDecimal(dose).multiply(BigDecimal.valueOf((long) days * perDay)))
                .dosage(perDay + " lần/ngày").durationDays(days).dosesPerDay(perDay).doseQuantity(new BigDecimal(dose))
                .startDate(start).endDate(start.plusDays(days - 1L)).build());
    }

    private List<CareTask> medicationTasks(LocalDate day) {
        return careTasks.findByTaskDate(day).stream()
                .filter(t -> t.getTaskType() == CareTaskType.MEDICATION && horse.getId().equals(t.getHorse().getId()))
                .toList();
    }

    @Test
    void dailyGenerationCreatesOneTaskPerDoseForTheStallGroomOnlyWhilePrescriptionRuns() {
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        Prescription p = prescription(tomorrow, 2, 3, "5");

        careTaskService.generateFor(tomorrow);
        careTaskService.generateFor(tomorrow);
        List<CareTask> tasks = medicationTasks(tomorrow);
        assertThat(tasks).hasSize(3).allSatisfy(t -> {
            assertThat(t.getGroom()).isEqualTo(groom);
            assertThat(t.getPrescriptionId()).isEqualTo(p.getId());
            assertThat(t.getItems()).singleElement().satisfies(i -> {
                assertThat(i.getSupply()).isEqualTo(medicine);
                assertThat(i.getPlannedQuantity()).isEqualByComparingTo("5");
            });
        });
        assertThat(tasks).extracting(CareTask::getDueTime)
                .containsExactlyInAnyOrder(LocalTime.of(8, 0), LocalTime.of(14, 0), LocalTime.of(20, 0));

        LocalDate after = tomorrow.plusDays(2);
        careTaskService.generateFor(after);
        assertThat(medicationTasks(after)).isEmpty();
    }

    @Test
    void dosesPassedOnThePrescriptionDayMoveToTheEndSoTheHorseGetsEveryDose() {
        // Kê 1 liều/ngày trong 3 ngày lúc 10:00 (đã qua 08:00): uống ngày 2, 3, 4 thay vì chỉ 2 liều.
        LocalDate start = LocalDate.now().plusDays(1);
        MedicalRecord exam = records.save(MedicalRecord.builder().horse(horse).vet(vet).examType(ExamType.INCIDENT)
                .examDate(start.atTime(10, 0)).build());
        int skipped = CareTaskService.passedDoses(1, LocalTime.of(10, 0));
        Prescription p = prescriptions.save(Prescription.builder().record(exam).supply(medicine)
                .quantity(new BigDecimal("3")).dosage("1 lần/ngày").durationDays(3).dosesPerDay(1)
                .doseQuantity(BigDecimal.ONE).startDate(start).skippedDoses(skipped)
                .endDate(CareTaskService.lastDoseDate(start, 1, 3, skipped)).build());
        assertThat(skipped).isEqualTo(1);
        assertThat(p.getEndDate()).isEqualTo(start.plusDays(3));

        int total = 0;
        for (int d = 0; d <= 4; d++) {
            careTaskService.generateFor(start.plusDays(d));
            total += medicationTasks(start.plusDays(d)).size();
        }
        assertThat(medicationTasks(start)).isEmpty();
        assertThat(medicationTasks(start.plusDays(3))).hasSize(1);
        assertThat(total).isEqualTo(3);

        // 2 liều/ngày kê lúc 15:00: liều 08:00 dời, đợt 2 ngày = 4 liều kết thúc 08:00 ngày thứ 3.
        assertThat(CareTaskService.lastDoseDate(start, 2, 2, CareTaskService.passedDoses(2, LocalTime.of(15, 0))))
                .isEqualTo(start.plusDays(2));
    }

    @Test
    void ownerSeesEachDoseWithTimeStatusAndGroomButOtherOwnersCannot() {
        LocalDate day = LocalDate.now().plusDays(1);
        Prescription p = prescription(day, 1, 2, "3");
        careTaskService.generateFor(day);

        var doses = horseService.medicationDoses(horse.getId(), p.getId(), auth(owner));
        assertThat(doses).extracting(d -> d.dueTime()).containsExactly(LocalTime.of(8, 0), LocalTime.of(20, 0));
        assertThat(doses).allSatisfy(d -> {
            assertThat(d.status()).isEqualTo(CareTaskStatus.PENDING);
            assertThat(d.groomName()).isEqualTo(groom.getFullName());
            assertThat(d.plannedQuantity()).isEqualByComparingTo("3");
        });

        User stranger = user("other@med.test", RoleCode.HORSE_OWNER);
        assertThatThrownBy(() -> horseService.medicationDoses(horse.getId(), p.getId(), auth(stranger)))
                .isInstanceOf(com.rtms.exception.ApiException.class);
    }

    @Test
    void groomConfirmsDoseWithoutTakingStockTwice() {
        prescription(LocalDate.now(), 1, 4, "2");
        careTaskService.generateFor(LocalDate.now());
        CareTask dose = medicationTasks(LocalDate.now()).getFirst();
        BigDecimal before = supplyService.bookQuantity(medicine.getId(), store.getId());

        var done = careTaskService.confirm(dose.getId(), new ConfirmCareTaskRequest(List.of(), null, null, false), auth(groom));
        assertThat(done.status()).isEqualTo(CareTaskStatus.DONE);
        assertThat(supplyService.bookQuantity(medicine.getId(), store.getId())).isEqualByComparingTo(before);
    }

    @Test
    void prescribingSplitsTheTotalIntoDosesAndAddsTodaysRemainingDoses() {
        MedicalRecord exam = records.save(MedicalRecord.builder().horse(horse).vet(vet).examType(ExamType.INCIDENT)
                .examDate(LocalDateTime.now()).build());
        prescriptionService.dispense(exam, List.of(new TreatmentExamRequest.Medicine(medicine.getId(), new BigDecimal("24"),
                "4 lần/ngày", 3, null, 4, null)));

        Prescription line = exam.getMedicines().getFirst();
        assertThat(line.getDoseQuantity()).isEqualByComparingTo("2");
        // Giờ uống đã qua hôm nay dời sang cuối đợt: đủ 12 liều, ngày cuối lùi thêm 1 ngày nếu có liều bị dời.
        assertThat(line.getEndDate()).isEqualTo(LocalDate.now().plusDays(line.getSkippedDoses() > 0 ? 3 : 2));
        long remaining = CareTaskService.doseTimes(4).stream().filter(t -> !t.isBefore(LocalTime.now().withNano(0))).count();
        assertThat(medicationTasks(LocalDate.now())).hasSizeBetween((int) Math.max(0, remaining - 1), (int) remaining);
        assertThat(supplyService.bookQuantity(medicine.getId(), store.getId())).isEqualByComparingTo("76");

        assertThatThrownBy(() -> prescriptionService.dispense(exam, List.of(new TreatmentExamRequest.Medicine(
                medicine.getId(), new BigDecimal("3"), "x", 2, null, 2, new BigDecimal("1")))))
                .hasMessageContaining("không đủ cho 2 liều/ngày");
    }
}
