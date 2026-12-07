package com.rtms.dto.request;

/** Club Manager đổi HLV và/hoặc bác sĩ thú y phụ trách ngựa; để trống trường nào thì giữ nguyên người đó. */
public record AssignStaffRequest(Long trainerId, Long vetId) {}
