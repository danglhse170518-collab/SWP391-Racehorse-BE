package com.rtms.dto.response;

import java.math.BigDecimal;
import java.util.List;

/** Hai gói dịch vụ với giá hiện tại và quyền lợi, cùng hạn thanh toán tháng đầu sau khi được nhận. */
public record PackageCatalogResponse(List<PackageOption> packages, int paymentDueDays) {

    /**
     * maxSessionsPerWeek, maxRacesPerMonth, routineExamGapDays null: không giới hạn (gói nâng cao khám mọi đợt của khu).
     * heavyTraining: được tập cường độ Nặng. routineExamIncluded: phí khám định kỳ đã gồm trong gói.
     * vitalsEverySession: bác sĩ nhập sinh hiệu sau mọi buổi (gói cơ bản chỉ buổi Vừa).
     * trainingVideos, weeklyReport: chủ ngựa xem video đánh giá buổi tập và báo cáo tuần.
     */
    public record PackageOption(String code, String label, BigDecimal monthlyFee, Integer maxSessionsPerWeek,
                                boolean heavyTraining, boolean raceEntry, Integer maxRacesPerMonth,
                                Integer routineExamGapDays, boolean routineExamIncluded, boolean vitalsEverySession,
                                boolean trainingVideos, boolean weeklyReport, List<String> features) {}
}
