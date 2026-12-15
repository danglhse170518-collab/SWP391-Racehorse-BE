package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.DirectPurchaseRequest;
import com.rtms.dto.request.RecordSharedUseRequest;
import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** BR-42: vật tư dùng chung trừ kho của khu, cuối tháng chia đều chi phí cho các ngựa ở khu trong tháng. */
@SpringBootTest
@Transactional
class SharedSupplyTest {

    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired StableAreaRepository areas;
    @Autowired StallRepository stalls;
    @Autowired HorseRepository horses;
    @Autowired SupplyRepository supplies;
    @Autowired CostEntryRepository costs;
    @Autowired SupplyService supplyService;
    @Autowired SharedSupplyService service;

    User groom, otherGroom, manager, owner;
    StableArea area;
    Supply bedding;
    Horse first, second;

    @BeforeEach
    void setUp() {
        groom = user("groom@shared.test", RoleCode.GROOM);
        otherGroom = user("groom2@shared.test", RoleCode.GROOM);
        manager = user("cm@shared.test", RoleCode.CLUB_MANAGER);
        owner = user("owner@shared.test", RoleCode.HORSE_OWNER);
        area = areas.save(StableArea.builder().name("Khu SHARED").build());
        first = horse("HSH01", stalls.save(Stall.builder().area(area).code("SH-01").groom(groom).build()));
        second = horse("HSH02", stalls.save(Stall.builder().area(area).code("SH-02").groom(groom).build()));
        bedding = supplies.save(Supply.builder().code("SH-BED").name("Rơm lót chuồng").category(SupplyCategory.TOOL)
                .unit("bao").unitPrice(new BigDecimal("1000")).minLevel(BigDecimal.ZERO).build());
        supplyService.purchase(new DirectPurchaseRequest(bedding.getId(), area.getId(), new BigDecimal("10"),
                new BigDecimal("1000")), auth(manager));
    }

    private User user(String email, RoleCode role) {
        return users.save(User.builder().role(roles.findByCode(role).orElseThrow()).fullName("Test " + role)
                .email(email).phone(String.format("076%07d", Math.abs(email.hashCode()) % 10_000_000))
                .passwordHash("x").emailVerified(true).build());
    }

    private Horse horse(String code, Stall stall) {
        return horses.save(Horse.builder().code(code).name("Ngựa " + code).photoUrl("/h.jpg").sex(HorseSex.MALE)
                .owner(owner).stall(stall).lifeStatus(LifeStatus.ACTIVE).build());
    }

    private static AuthUser auth(User u) {
        return new AuthUser(u.getId(), u.getEmail(), u.getRole().getCode(), Set.of(), false, "t", Instant.now());
    }

    private static HttpStatus statusOf(Throwable e) {
        return ((ApiException) e).getStatus();
    }

    @Test
    void groomRecordsSharedUseOfOwnAreaOnly() {
        var tx = service.recordUse(new RecordSharedUseRequest(bedding.getId(), area.getId(), new BigDecimal("3"), null), auth(groom));
        assertThat(tx.txType()).isEqualTo(SupplyTxType.SHARED_USE);
        assertThat(supplyService.bookQuantity(bedding.getId(), area.getId())).isEqualByComparingTo("7");

        assertThatThrownBy(() -> service.recordUse(new RecordSharedUseRequest(bedding.getId(), area.getId(),
                BigDecimal.ONE, null), auth(otherGroom))).satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.FORBIDDEN));
        assertThatThrownBy(() -> service.recordUse(new RecordSharedUseRequest(bedding.getId(), area.getId(),
                new BigDecimal("20"), null), auth(groom))).satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void monthEndSplitsTheCostEquallyOnceAndKeepsTheTotal() {
        service.recordUse(new RecordSharedUseRequest(bedding.getId(), area.getId(), new BigDecimal("3"), null), auth(groom));
        Horse third = horse("HSH03", stalls.save(Stall.builder().area(area).code("SH-03").groom(groom).build()));

        var result = service.allocate(YearMonth.now());
        var entries = costs.findBySourceTypeAndSourceId(SharedSupplyService.SOURCE, area.getId().longValue());
        assertThat(result.entries()).isEqualTo(3);
        assertThat(entries).hasSize(3).allSatisfy(c -> assertThat(c.getCategory()).isEqualTo(CostCategory.SHARED));
        assertThat(entries.stream().map(CostEntry::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo("3000");
        assertThat(entries).extracting(c -> c.getHorse().getId())
                .containsExactlyInAnyOrder(first.getId(), second.getId(), third.getId());

        assertThat(service.allocate(YearMonth.now()).entries()).isZero();
        assertThat(service.allocate(YearMonth.now().minusMonths(1)).entries()).isZero();
    }
}
