package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.ChangePasswordRequest;
import com.rtms.dto.request.LoginRequest;
import com.rtms.dto.request.RegisterOwnerRequest;
import com.rtms.dto.response.LoginResponse;
import com.rtms.dto.response.UserInfo;

public interface AuthService {
    String MSG_BAD_CREDENTIALS = "Email hoặc mật khẩu không đúng.";

    LoginResponse login(LoginRequest request);
    LoginResponse register(RegisterOwnerRequest request);
    void logout(AuthUser principal);
    UserInfo me(AuthUser principal);
    LoginResponse changePassword(AuthUser principal, ChangePasswordRequest request);
}
