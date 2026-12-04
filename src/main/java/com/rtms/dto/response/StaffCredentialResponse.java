package com.rtms.dto.response;

/** Trả về một lần duy nhất khi tạo tài khoản hoặc đặt lại mật khẩu: Quản lý giao mật khẩu tạm cho nhân viên. */
public record StaffCredentialResponse(StaffResponse account, String temporaryPassword) {}
