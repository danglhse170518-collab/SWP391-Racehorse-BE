package com.rtms.dto.response;

import java.util.List;

/**
 * Số ngựa đang phụ trách của từng HLV, bác sĩ và Groom (BR-57); người đầu mỗi danh sách là gợi ý khi nhận ngựa.
 * HLV tính theo số ngựa có giáo án đang chạy, bác sĩ theo số ngựa phụ trách, Groom theo số ngựa trong ô chuồng.
 */
public record StaffWorkloadResponse(List<StaffLoad> trainers, List<StaffLoad> vets, List<StaffLoad> grooms) {

    /** load: con số so với limit; full = đã chạm giới hạn. */
    public record StaffLoad(Long id, String fullName, long horses, long activePlans, long load, int limit, boolean full) {}
}
