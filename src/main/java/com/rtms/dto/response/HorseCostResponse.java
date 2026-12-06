package com.rtms.dto.response;

import com.rtms.entity.CostEntry;
import com.rtms.entity.enums.CostCategory;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Chi phí một tháng của ngựa: tổng, tổng theo nhóm và từng khoản. */
public record HorseCostResponse(Long horseId, String horseName, String month, BigDecimal total,
                                Map<CostCategory, BigDecimal> byCategory, List<Entry> entries) {

    public record Entry(Long id, LocalDate costDate, CostCategory category, String categoryName, String description,
                        BigDecimal amount, boolean billed) {
        public static Entry from(CostEntry c) {
            return new Entry(c.getId(), c.getCostDate(), c.getCategory(), c.getCategory().getDisplayName(),
                    c.getDescription(), c.getAmount(), c.getInvoiceLineId() != null);
        }
    }
}
