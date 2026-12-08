package com.eduhub.identity.api.controller;

import com.eduhub.identity.api.dto.request.ChangePasswordRequest;
import com.eduhub.identity.api.dto.request.LoginRequest;
import com.eduhub.identity.api.dto.request.LogoutRequest;
import com.eduhub.identity.api.dto.request.RefreshTokenRequest;
import com.eduhub.identity.api.dto.response.LoginResponse;
import com.eduhub.identity.api.dto.response.RefreshTokenResponse;
import com.eduhub.identity.application.service.AuthApplicationService;
import com.eduhub.shared.common.ApiResponse;
import com.eduhub.shared.common.ApiResponseFactory;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {
    private final ApiResponseFactory apiResponseFactory;
    private final AuthApplicationService authService;

    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return apiResponseFactory.success(authService.login(request));
    }

    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<RefreshTokenResponse>> refreshTokens(
            @Valid @RequestBody RefreshTokenRequest request) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(apiResponseFactory.success(authService.refreshTokens(request)));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(
            @AuthenticationPrincipal Jwt authenticatedJwt, @Valid @RequestBody LogoutRequest request) {
        authService.logout(authenticatedJwt, request.getRefreshToken());
        return apiResponseFactory.successWithMessage("Đăng xuất thành công");
    }

    @PostMapping("/change-password")
    public ApiResponse<Void> changePassword(
            @AuthenticationPrincipal Jwt authenticatedJwt, @Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(authenticatedJwt, request);
        return apiResponseFactory.successWithMessage("Đổi mật khẩu thành công. Vui lòng đăng nhập lại.");
    }
}
