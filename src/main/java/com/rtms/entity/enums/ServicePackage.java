package com.rtms.entity.enums;

/**
 * Gói dịch vụ trọn gói của ngựa: cả hai đều gồm ô chuồng, chăm sóc, khẩu phần, khám định kỳ và đăng ký đua.
 * Khác nhau ở huấn luyện: Cơ bản tối đa package.basic.max_sessions_per_week buổi mỗi tuần, Nâng cao không giới hạn.
 * Giá mỗi tháng do Club Manager chỉnh (fee.package.*_monthly_vnd).
 */
public enum ServicePackage {
    BASIC("Gói cơ bản"), ADVANCED("Gói nâng cao");

    private final String label;

    ServicePackage(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
