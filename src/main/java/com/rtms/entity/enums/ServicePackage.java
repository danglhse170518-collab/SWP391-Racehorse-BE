package com.rtms.entity.enums;

/**
 * Gói dịch vụ trọn gói của ngựa: cả hai đều gồm ô chuồng, chăm sóc và huấn luyện.
 * Cơ bản: tối đa vài buổi tập mỗi tuần (cài đặt), không đăng ký đua. Nâng cao: huấn luyện đầy đủ và đăng ký đua.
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
