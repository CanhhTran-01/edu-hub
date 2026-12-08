package com.eduhub.people.api.controller;

import com.eduhub.people.api.dto.request.UpdateMyProfileRequest;
import com.eduhub.people.api.dto.response.StudentResponse;
import com.eduhub.people.application.service.StudentSelfService;
import com.eduhub.shared.common.ApiResponse;
import com.eduhub.shared.common.ApiResponseFactory;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class StudentSelfController {
    private final ApiResponseFactory apiResponseFactory;
    private final StudentSelfService studentSelfService;

    // TODO(AUTHORIZATION): Khi triển khai phân quyền, chỉ STUDENT được xem/sửa hồ sơ của chính mình tại /me.
    //  SYSTEM_ADMIN không có ngoại lệ cập nhật hồ sơ sinh viên. Hiện chỉ xác thực, chưa chặn theo role.

    @GetMapping("/students/me")
    public ApiResponse<StudentResponse> getMyProfile(@AuthenticationPrincipal Jwt authenticatedJwt) {
        return apiResponseFactory.success(studentSelfService.getMyProfile(authenticatedJwt));
    }

    @PatchMapping("/students/me")
    public ApiResponse<StudentResponse> updateMyProfile(
            @AuthenticationPrincipal Jwt authenticatedJwt, @Valid @RequestBody UpdateMyProfileRequest request) {
        return apiResponseFactory.success(studentSelfService.updateMyProfile(authenticatedJwt, request));
    }
}
