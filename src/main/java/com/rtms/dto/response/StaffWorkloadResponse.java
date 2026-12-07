package com.rtms.dto.response;

import java.util.List;

/** Số ngựa đang phụ trách của từng HLV và bác sĩ (BR-57); người đầu mỗi danh sách là gợi ý khi nhận ngựa. */
public record StaffWorkloadResponse(List<StaffLoad> trainers, List<StaffLoad> vets) {

    public record StaffLoad(Long id, String fullName, long horses, long activePlans) {}
}
