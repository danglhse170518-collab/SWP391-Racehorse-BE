package com.rtms.service;

import com.rtms.entity.enums.ServicePackage;
import com.rtms.exception.ApiException;

/**
 * Giới hạn huấn luyện theo gói dịch vụ, dùng chung cho mẫu, giáo án (tạo, ghi đè, sửa) và đổi gói. Hàm thuần:
 * không đọc database. Cự ly 200–5.000 m cho cả hai gói; gói Cơ bản không có buổi Nặng và có trần số buổi/tuần.
 */
final class PackageTrainingRules {

    static final int MIN_DISTANCE_M = TrainingRules.MIN_DISTANCE_M;
    static final int MAX_DISTANCE_M = TrainingRules.MAX_DISTANCE_M;
    static final int MIN_SESSIONS_PER_WEEK = 1;
    static final int MAX_SESSIONS_PER_WEEK = 14;

    private PackageTrainingRules() {
    }

    /**
     * Kiểm tra bộ thông số; tham số null thì bỏ qua điều kiện tương ứng.
     *
     * @param pkg             gói áp dụng; null chỉ kiểm các luật chung cho mọi gói
     * @param basicMaxPerWeek trần số buổi/tuần của gói Cơ bản; null hoặc không dương = không có trần
     */
    static void validate(ServicePackage pkg, Integer sessionsPerWeek, Integer minDistance, Integer maxDistance,
                         Integer light, Integer medium, Integer heavy, Integer basicMaxPerWeek) {
        checkDistance(minDistance, maxDistance);
        checkMix(light, medium, heavy);
        if (pkg == ServicePackage.BASIC && heavy != null && heavy > 0) {
            throw ApiException.badRequest("Gói cơ bản chỉ tập cường độ Nhẹ hoặc Vừa, tỷ lệ Nặng phải bằng 0%.");
        }
        checkSessionsPerWeek(pkg, sessionsPerWeek, basicMaxPerWeek);
    }

    static void checkDistance(Integer minDistance, Integer maxDistance) {
        if (outOfRange(minDistance) || outOfRange(maxDistance)) {
            throw ApiException.badRequest("Cự ly từ " + MIN_DISTANCE_M + " đến " + MAX_DISTANCE_M + " m.");
        }
        if (minDistance != null && maxDistance != null && minDistance > maxDistance) {
            throw ApiException.badRequest("Cự ly tối thiểu không được lớn hơn cự ly tối đa.");
        }
    }

    static void checkMix(Integer light, Integer medium, Integer heavy) {
        if (light != null && medium != null && heavy != null && light + medium + heavy != 100) {
            throw ApiException.badRequest("Tổng tỷ lệ Nhẹ, Vừa, Nặng phải bằng 100%.");
        }
    }

    static void checkSessionsPerWeek(ServicePackage pkg, Integer sessionsPerWeek, Integer basicMaxPerWeek) {
        if (sessionsPerWeek == null) return;
        if (sessionsPerWeek < MIN_SESSIONS_PER_WEEK || sessionsPerWeek > MAX_SESSIONS_PER_WEEK) {
            throw ApiException.badRequest("Số buổi mỗi tuần từ " + MIN_SESSIONS_PER_WEEK + " đến "
                    + MAX_SESSIONS_PER_WEEK + ".");
        }
        if (pkg == ServicePackage.BASIC && basicMaxPerWeek != null && basicMaxPerWeek > 0
                && sessionsPerWeek > basicMaxPerWeek) {
            throw ApiException.badRequest("Gói cơ bản tối đa " + basicMaxPerWeek + " buổi mỗi tuần.");
        }
    }

    /** Lý do một bộ thông số không hợp lệ với gói Cơ bản (dùng khi hạ gói), hoặc null nếu hợp lệ. */
    static String basicViolation(Integer sessionsPerWeek, Integer heavy, Integer basicMaxPerWeek) {
        if (heavy != null && heavy > 0) return "Có buổi cường độ Nặng (" + heavy + "%).";
        if (sessionsPerWeek != null && basicMaxPerWeek != null && basicMaxPerWeek > 0 && sessionsPerWeek > basicMaxPerWeek) {
            return sessionsPerWeek + " buổi/tuần, vượt trần " + basicMaxPerWeek + " buổi/tuần của gói Cơ bản.";
        }
        return null;
    }

    private static boolean outOfRange(Integer distance) {
        return distance != null && (distance < MIN_DISTANCE_M || distance > MAX_DISTANCE_M);
    }
}
