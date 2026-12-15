package com.rtms.dto.response;

import java.math.BigDecimal;
import java.util.List;

/** Hai gói dịch vụ với giá hiện tại và quyền lợi, cùng hạn thanh toán tháng đầu sau khi được nhận. */
public record PackageCatalogResponse(List<PackageOption> packages, int paymentDueDays) {

    /**
     * maxSessionsPerWeek, maxRacesPerMonth null: không giới hạn. heavyTraining: được tập cường độ Nặng.
     */
    public record PackageOption(String code, String label, BigDecimal monthlyFee, Integer maxSessionsPerWeek,
                                boolean heavyTraining, boolean raceEntry, Integer maxRacesPerMonth, List<String> features) {}
}
