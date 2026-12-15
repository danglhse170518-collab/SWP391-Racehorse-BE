package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.RecordSharedUseRequest;
import com.rtms.dto.response.SupplyTransactionResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.StableArea;
import com.rtms.entity.Supply;
import com.rtms.entity.SupplyTransaction;
import com.rtms.entity.User;
import com.rtms.entity.enums.CostCategory;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.SupplyCategory;
import com.rtms.entity.enums.SupplyTxType;
import com.rtms.exception.ApiException;
import com.rtms.repository.CostEntryRepository;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.StallAssignmentRepository;
import com.rtms.repository.SupplyTransactionRepository;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Vật tư dùng chung theo khu (BR-42): không tính theo từng việc; cuối tháng chi phí đã dùng ở mỗi khu
 * được chia đều cho các ngựa ở khu đó trong tháng, ghi thành chi phí loại "Vật tư dùng chung" của từng ngựa.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SharedSupplyService {

    static final String SOURCE = "SHARED_SUPPLY";
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MM/yyyy");

    private final SupplyService supplyService;
    private final StallService stallService;
    private final UserRepository userRepository;
    private final SupplyTransactionRepository transactionRepository;
    private final StallAssignmentRepository assignmentRepository;
    private final HorseRepository horseRepository;
    private final CostEntryRepository costEntryRepository;
    private final CostEntryService costEntryService;
    private final AuditLogService auditLogService;

    /** Groom ghi lượng dùng chung ở khu mình phụ trách; Club Manager ghi cho mọi khu. Trừ kho của khu. */
    @Transactional
    public SupplyTransactionResponse recordUse(RecordSharedUseRequest req, AuthUser user) {
        Supply supply = supplyService.getActiveSupply(req.supplyId(), SupplyCategory.TOOL);
        StableArea area = stallService.getArea(req.areaId());
        if (area.isMedicineStore()) throw ApiException.badRequest("Kho thuốc không dùng cho vật tư dùng chung.");
        if (user.role() == RoleCode.GROOM && !stallService.areaIdsOfGroom(user.id()).contains(area.getId())) {
            throw ApiException.forbidden("Bạn chỉ ghi được vật tư dùng chung ở khu mình phụ trách.");
        }
        User by = userRepository.getReferenceById(user.id());
        String note = req.note() == null || req.note().isBlank() ? "Dùng chung tại " + area.getName() : req.note().trim();
        SupplyTransaction tx = supplyService.move(supply, area, req.quantity().negate(), SupplyTxType.SHARED_USE, null,
                by, supply.getUnitPrice(), "SHARED_USE", null, note);
        auditLogService.log(by, "SHARED_SUPPLY_USE", "supply_transactions", tx.getId(),
                supply.getName() + " - " + CareAccess.qty(req.quantity()) + " " + supply.getUnit() + " tại " + area.getName());
        return SupplyTransactionResponse.from(tx);
    }

    public record Allocation(int areas, int entries) {}

    /**
     * Chia chi phí vật tư dùng chung của một tháng. Chạy lại không ghi trùng (mỗi khu mỗi tháng một lần).
     * Số lẻ sau khi chia đều cộng vào ngựa đầu tiên để tổng khớp đúng chi phí của khu.
     */
    @Transactional
    public Allocation allocate(YearMonth month) {
        LocalDateTime from = month.atDay(1).atStartOfDay();
        LocalDateTime to = month.plusMonths(1).atDay(1).atStartOfDay();
        LocalDate costDate = month.atEndOfMonth();
        int areas = 0, entries = 0;
        for (Object[] row : transactionRepository.sharedUseCostByArea(from, to)) {
            Integer areaId = (Integer) row[0];
            BigDecimal total = ((BigDecimal) row[1]).setScale(0, RoundingMode.HALF_UP);
            if (total.signum() <= 0
                    || costEntryRepository.existsBySourceTypeAndSourceIdAndCostDate(SOURCE, areaId.longValue(), costDate)) {
                continue;
            }
            List<Horse> horses = horsesInArea(areaId, from, to);
            if (horses.isEmpty()) {
                log.info("Shared supplies of area {} in {}: no horse to charge", areaId, month);
                continue;
            }
            BigDecimal count = BigDecimal.valueOf(horses.size());
            BigDecimal share = total.divide(count, 0, RoundingMode.DOWN);
            BigDecimal rest = total.subtract(share.multiply(count));
            String areaName = stallService.getArea(areaId).getName();
            for (int i = 0; i < horses.size(); i++) {
                BigDecimal amount = i == 0 ? share.add(rest) : share;
                costEntryService.record(horses.get(i), CostCategory.SHARED, amount, SOURCE, areaId.longValue(),
                        "Vật tư dùng chung " + areaName + " tháng " + month.format(MONTH) + " (chia đều "
                                + horses.size() + " ngựa)", costDate);
                entries++;
            }
            areas++;
        }
        log.info("Allocated shared supplies for {}: {} areas, {} cost entries", month, areas, entries);
        return new Allocation(areas, entries);
    }

    /** Ngựa ở khu trong tháng: theo lịch sử vào/ra ô chuồng, cộng ngựa đang ở khu mà chưa có lịch sử. */
    private List<Horse> horsesInArea(Integer areaId, LocalDateTime from, LocalDateTime to) {
        Map<Long, Horse> byId = new LinkedHashMap<>();
        assignmentRepository.horsesInAreaBetween(areaId, from, to).forEach(h -> byId.putIfAbsent(h.getId(), h));
        horseRepository.findByStall_Area_IdAndLifeStatus(areaId, LifeStatus.ACTIVE).forEach(h -> byId.putIfAbsent(h.getId(), h));
        return byId.values().stream().sorted(Comparator.comparing(Horse::getId)).toList();
    }
}
