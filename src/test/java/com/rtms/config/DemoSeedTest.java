package com.rtms.config;

import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.ServicePackage;
import com.rtms.entity.enums.StallStatus;
import com.rtms.entity.enums.SupplyCategory;
import com.rtms.repository.CareTaskRepository;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.TrainingPlanRepository;
import com.rtms.repository.TrainingSessionRepository;
import com.rtms.repository.SupplyStockRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/** Dữ liệu demo: 2 ngựa đã nhập trung tâm của owner.demo và vật tư mẫu đặt đúng kho. */
@SpringBootTest(properties = {"app.seed.demo-horses=true", "app.seed.demo-supplies=true"})
@Transactional
class DemoSeedTest {

    @Autowired HorseRepository horses;
    @Autowired SupplyStockRepository stocks;
    @Autowired TrainingPlanRepository plans;
    @Autowired TrainingSessionRepository sessions;
    @Autowired CareTaskRepository careTasks;
    @Autowired com.rtms.repository.DietPlanRepository diets;
    @Autowired com.rtms.repository.StallRepository stalls;
    @Autowired com.rtms.repository.UserRepository users;
    @Autowired DataInitializer initializer;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Test
    void defaultProfileSchedulesJobs(@Autowired ScheduledAnnotationBeanPostProcessor scheduler) {
        assertThat(scheduler.getScheduledTasks()).isNotEmpty();
    }

    private com.rtms.entity.CareTask task(com.rtms.entity.Horse horse, com.rtms.entity.enums.CareTaskType type,
                                          com.rtms.entity.enums.CareTaskStatus status, int daysAgo) {
        var t = com.rtms.entity.CareTask.builder().horse(horse).taskType(type).status(status)
                .taskDate(java.time.LocalDate.now().minusDays(daysAgo)).dueTime(java.time.LocalTime.of(6, 0)).build();
        if (type == com.rtms.entity.enums.CareTaskType.FEEDING) {
            t.setMeal(com.rtms.entity.enums.Meal.MORNING);
            t.getItems().add(com.rtms.entity.CareTaskItem.builder().careTask(t).supply(stocks.findAll().getFirst().getSupply())
                    .plannedQuantity(new java.math.BigDecimal("2.5")).build());
        }
        return careTasks.saveAndFlush(t);
    }

    @Test
    void oldMissedMealsOfDemoHorsesAreMarkedFedOnlyOnce() {
        var feeding = com.rtms.entity.enums.CareTaskType.FEEDING;
        var missed = com.rtms.entity.enums.CareTaskStatus.MISSED;
        var demo = horses.findAll().stream().filter(h -> "DEMO-02".equals(h.getCode())).findFirst().orElseThrow();
        var other = horses.saveAndFlush(com.rtms.entity.Horse.builder().code("REAL-01").name("Ngựa thật").photoUrl("/h.jpg")
                .sex(com.rtms.entity.enums.HorseSex.MALE).lifeStatus(LifeStatus.ACTIVE).build());
        var old = task(demo, feeding, missed, 2);
        var cleaning = task(demo, com.rtms.entity.enums.CareTaskType.CLEANING, missed, 2);
        var real = task(other, feeding, missed, 2);
        var today = task(demo, feeding, com.rtms.entity.enums.CareTaskStatus.PENDING, 0);

        jdbc.update("DELETE FROM system_settings WHERE setting_key = 'demo.old_meals_fed'");
        initializer.markOldDemoMealsFed();
        assertThat(old.getStatus()).isEqualTo(com.rtms.entity.enums.CareTaskStatus.DONE);
        assertThat(old.getDoneAt()).isEqualTo(old.getTaskDate().atTime(6, 10));
        assertThat(old.getItems()).allSatisfy(i -> assertThat(i.getActualQuantity()).isEqualByComparingTo("2.5"));
        assertThat(cleaning.getStatus()).isEqualTo(missed);
        assertThat(real.getStatus()).isEqualTo(missed);
        assertThat(today.getStatus()).isEqualTo(com.rtms.entity.enums.CareTaskStatus.PENDING);

        var later = task(demo, feeding, missed, 1);
        initializer.markOldDemoMealsFed();
        assertThat(later.getStatus()).isEqualTo(missed);
    }

    @Test
    void demoOwnerHasAdmittedHorsesAndSuppliesAreStockedInTheRightPlaces() {
        var demo = horses.findAll().stream().filter(h -> h.getCode() != null && h.getCode().startsWith("DEMO-")).toList();
        assertThat(demo).hasSize(5).allSatisfy(h -> {
            assertThat(h.getLifeStatus()).isEqualTo(LifeStatus.ACTIVE);
            assertThat(h.getStall().getStatus()).isEqualTo(StallStatus.OCCUPIED);
            assertThat(h.getTrainer()).isNotNull();
            assertThat(h.getVet()).isNotNull();
            assertThat(h.getPhotoUrl()).startsWith("https://");
        });
        assertThat(demo).extracting(h -> h.getOwner().getEmail()).containsExactlyInAnyOrder("owner.demo@rtms.local",
                "owner.demo@rtms.local", "owner1@rtms.local", "owner2@rtms.local", "owner3@rtms.local");
        assertThat(demo).extracting(h -> h.getTrainer().getEmail()).contains("trainer@rtms.local", "trainer2@rtms.local");
        // Groom theo từng ngựa, mỗi Groom tối đa 2 ngựa.
        assertThat(demo).allSatisfy(h -> assertThat(h.getGroom()).isNotNull());
        assertThat(demo.stream().collect(java.util.stream.Collectors.groupingBy(h -> h.getGroom().getEmail(),
                java.util.stream.Collectors.counting())).values()).allSatisfy(n -> assertThat(n).isLessThanOrEqualTo(2L));
        assertThat(demo).filteredOn(h -> h.getCode().equals("DEMO-05"))
                .allSatisfy(h -> assertThat(h.getGroom().getEmail()).isEqualTo("groom3@rtms.local"));
        assertThat(demo).filteredOn(h -> h.getCode().equals("DEMO-02"))
                .allSatisfy(h -> assertThat(h.getGroom().getEmail()).isEqualTo("groom4@rtms.local"));
        assertThat(users.findByEmailIgnoreCase("vet2@rtms.local")).hasValueSatisfying(v ->
                assertThat(v.getRole().getCode()).isEqualTo(com.rtms.entity.enums.RoleCode.VETERINARIAN));
        // Hai bác sĩ chia ngựa demo: DEMO-04, DEMO-05 cho vet2, còn lại cho vet.
        assertThat(demo).allSatisfy(h -> assertThat(h.getVet().getEmail()).isEqualTo(
                h.getCode().equals("DEMO-04") || h.getCode().equals("DEMO-05") ? "vet2@rtms.local" : "vet@rtms.local"));
        // Ô trống thuộc groom4 (Khu A) và groom5 (Khu B), để tiếp nhận ngựa mới có Groom còn nhận được.
        var free = stalls.findAvailableForAdmission().stream().filter(st -> st.getCode().matches("[AB]-0[1-5]")).toList();
        assertThat(free).isNotEmpty().allSatisfy(st -> assertThat(st.getGroom().getEmail())
                .isEqualTo(st.getCode().startsWith("A") ? "groom4@rtms.local" : "groom5@rtms.local"));
        assertThat(demo).extracting(h -> h.getServicePackage()).contains(ServicePackage.ADVANCED, ServicePackage.BASIC);

        // Phân công việc: mỗi ngựa một giáo án, buổi tập có giao Groom, và việc chăm sóc hôm nay.
        var demoPlans = plans.findAll().stream().filter(p -> p.getHorse().getCode().startsWith("DEMO-")).toList();
        assertThat(demoPlans).hasSize(5);
        var demoSessions = sessions.findAll().stream()
                .filter(x -> x.getPlan().getHorse().getCode().startsWith("DEMO-")).toList();
        assertThat(demoSessions).hasSize(15).allSatisfy(x -> assertThat(x.getGroom()).isNotNull());
        var demoDiets = diets.findAll().stream().filter(d -> d.getHorse().getCode().startsWith("DEMO-")).toList();
        assertThat(demoDiets).hasSize(5);
        assertThat(demoDiets).extracting(d -> d.getStatus()).containsOnly(
                com.rtms.entity.enums.DietPlanStatus.ACTIVE, com.rtms.entity.enums.DietPlanStatus.PROPOSED);
        assertThat(demoDiets).filteredOn(d -> d.getStatus() == com.rtms.entity.enums.DietPlanStatus.ACTIVE).hasSize(4);
        assertThat(careTasks.findByTaskDate(java.time.LocalDate.now()))
                .filteredOn(t -> t.getHorse().getCode().startsWith("DEMO-")
                        && t.getTaskType() == com.rtms.entity.enums.CareTaskType.FEEDING).hasSize(12);
        assertThat(careTasks.findByTaskDate(java.time.LocalDate.now()))
                .filteredOn(t -> t.getHorse().getCode().startsWith("DEMO-"))
                .extracting(t -> t.getGroom().getEmail()).contains("groom@rtms.local", "groom2@rtms.local");

        var all = stocks.findAll();
        assertThat(all).filteredOn(s -> s.getSupply().getCategory() == SupplyCategory.MEDICINE)
                .isNotEmpty().allSatisfy(s -> assertThat(s.getArea().isMedicineStore()).isTrue());
        assertThat(all).filteredOn(s -> s.getSupply().getCategory() == SupplyCategory.FEED)
                .isNotEmpty().allSatisfy(s -> assertThat(s.getArea().isMedicineStore()).isFalse());
        assertThat(all).filteredOn(s -> s.getSupply().getCode().equals("FEED-OAT"))
                .allSatisfy(s -> assertThat(s.getQuantity()).isEqualByComparingTo("300"));
    }
}
