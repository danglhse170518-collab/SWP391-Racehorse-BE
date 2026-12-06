package com.rtms.dto.response;

/** Tài khoản vừa tạo hoặc vừa đặt lại mật khẩu, kèm mật khẩu tạm chỉ hiện một lần cho Club Manager. */
public record CreatedStaffAccountResponse(StaffAccountResponse account, String temporaryPassword) {}
