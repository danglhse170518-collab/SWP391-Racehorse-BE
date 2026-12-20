package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.HorseCostResponse;
import com.rtms.entity.CostEntry;
import com.rtms.entity.Horse;
import com.rtms.entity.enums.CostCategory;
import com.rtms.entity.enums.RoleCode;
import com.rtms.repository.CostEntryRepository;
import com.rtms.repository.HorseRepository;
import com.rtms.exception.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Ghi và xem chi phí của ngựa (BR-31). Hoá đơn tháng (Flow 06) đọc các khoản này. */
@Service
@RequiredArgsConstructor
public class CostEntryService {

    private final CostEntryRepository costEntryRepository;
    private final HorseRepository horses;

    /** Ghi một khoản chi phí; khoản bằng 0 thì bỏ qua. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Horse horse, CostCategory category, BigDecimal amount, String sourceType, Long sourceId,
                       String description, LocalDate costDate) {
        if (amount == null || amount.signum() <= 0) return;
        costEntryRepository.save(CostEntry.builder().horse(horse).category(category).amount(amount)
                .sourceType(sourceType).sourceId(sourceId).description(description).costDate(costDate).build());
    }

    /** Xoá các khoản của một nguồn chưa vào hoá đơn (ví dụ lượt đua bị huỷ). Khoản đã vào hoá đơn thì giữ. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int removeUnbilled(String sourceType, Long sourceId) {
        List<CostEntry> unbilled = costEntryRepository.findBySourceTypeAndSourceId(sourceType, sourceId).stream()
                .filter(c -> c.getInvoiceLineId() == null).toList();
        costEntryRepository.deleteAll(unbilled);
        return unbilled.size();
    }

    /** Chi phí tháng: quản lý xem mọi khoản; chủ ngựa chỉ xem khoản phải trả, không gồm chi phí nội bộ đã nằm trong gói. */
    @Transactional(readOnly = true)
    public HorseCostResponse monthly(Long horseId, YearMonth month, AuthUser user) {
        Horse horse = horses.findById(horseId).filter(h -> !h.isDeleted())
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        CareAccess.checkCanViewHorse(horse, user);
        List<CostEntry> entries = costEntryRepository.findByHorse_IdAndCostDateBetweenOrderByCostDateAscIdAsc(
                        horseId, month.atDay(1), month.atEndOfMonth()).stream()
                .filter(c -> user.role() != RoleCode.HORSE_OWNER || c.getCategory().billedUnderPackage()).toList();
        Map<CostCategory, BigDecimal> byCategory = new EnumMap<>(CostCategory.class);
        BigDecimal total = BigDecimal.ZERO;
        for (CostEntry c : entries) {
            byCategory.merge(c.getCategory(), c.getAmount(), BigDecimal::add);
            total = total.add(c.getAmount());
        }
        return new HorseCostResponse(horse.getId(), horse.getName(), month.toString(), total, byCategory,
                entries.stream().map(HorseCostResponse.Entry::from).toList());
    }
}
