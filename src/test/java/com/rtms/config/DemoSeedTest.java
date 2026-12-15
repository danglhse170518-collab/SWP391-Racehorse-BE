package com.rtms.config;

import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.ServicePackage;
import com.rtms.entity.enums.StallStatus;
import com.rtms.entity.enums.SupplyCategory;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.SupplyStockRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/** Dữ liệu demo: 2 ngựa đã nhập trung tâm của owner.demo và vật tư mẫu đặt đúng kho. */
@SpringBootTest(properties = {"app.seed.demo-horses=true", "app.seed.demo-supplies=true"})
@Transactional
class DemoSeedTest {

    @Autowired HorseRepository horses;
    @Autowired SupplyStockRepository stocks;

    @Test
    void demoOwnerHasAdmittedHorsesAndSuppliesAreStockedInTheRightPlaces() {
        var demo = horses.findAll().stream().filter(h -> h.getCode() != null && h.getCode().startsWith("DEMO-")).toList();
        assertThat(demo).hasSize(2).allSatisfy(h -> {
            assertThat(h.getOwner().getEmail()).isEqualTo("owner.demo@rtms.local");
            assertThat(h.getLifeStatus()).isEqualTo(LifeStatus.ACTIVE);
            assertThat(h.getStall().getStatus()).isEqualTo(StallStatus.OCCUPIED);
            assertThat(h.getTrainer()).isNotNull();
            assertThat(h.getVet()).isNotNull();
            assertThat(h.getPhotoUrl()).startsWith("https://");
        });
        assertThat(demo).extracting(h -> h.getServicePackage())
                .containsExactlyInAnyOrder(ServicePackage.ADVANCED, ServicePackage.BASIC);

        var all = stocks.findAll();
        assertThat(all).filteredOn(s -> s.getSupply().getCategory() == SupplyCategory.MEDICINE)
                .isNotEmpty().allSatisfy(s -> assertThat(s.getArea().isMedicineStore()).isTrue());
        assertThat(all).filteredOn(s -> s.getSupply().getCategory() == SupplyCategory.FEED)
                .isNotEmpty().allSatisfy(s -> assertThat(s.getArea().isMedicineStore()).isFalse());
        assertThat(all).filteredOn(s -> s.getSupply().getCode().equals("FEED-OAT"))
                .allSatisfy(s -> assertThat(s.getQuantity()).isEqualByComparingTo("300"));
    }
}
