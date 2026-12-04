package com.rtms.dto.request;

/** Người nhận bàn giao (cùng vai trò, đang hoạt động); bắt buộc khi nhân viên còn việc đang phụ trách. */
public record DeactivateAccountRequest(Long handoverToUserId) {}
