package com.eduhub.enrollment.api.controller;

import com.eduhub.enrollment.api.dto.request.RegisterModuleClassRequest;
import com.eduhub.enrollment.api.dto.response.*;
import com.eduhub.enrollment.api.dto.response.EnrollmentRegistrationOptionsResponse;
import com.eduhub.enrollment.api.dto.response.EnrollmentRegistrationResponse;
import com.eduhub.enrollment.application.service.EnrollmentApplicationService;
import com.eduhub.shared.common.ApiResponse;
import com.eduhub.shared.common.ApiResponseFactory;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/students/me")
@RequiredArgsConstructor
public class EnrollmentController {
    private final ApiResponseFactory apiResponseFactory;
    private final EnrollmentApplicationService enrollmentService;

    @GetMapping("/semesters/{semesterId}/registration")
    public ApiResponse<EnrollmentRegistrationOptionsResponse> findOptions(
            @AuthenticationPrincipal Jwt principal, @PathVariable Long semesterId) {
        return apiResponseFactory.success(enrollmentService.findOptions(principal, semesterId));
    }

    @PostMapping("/enrollments")
    public ApiResponse<EnrollmentRegistrationResponse> register(
            @AuthenticationPrincipal Jwt principal, @Valid @RequestBody RegisterModuleClassRequest request) {
        return apiResponseFactory.success(enrollmentService.register(principal, request));
    }

    @PostMapping("/enrollments/{enrollmentId}/drop")
    public ApiResponse<EnrollmentRegistrationResponse> drop(
            @AuthenticationPrincipal Jwt principal, @PathVariable Long enrollmentId) {
        return apiResponseFactory.success(enrollmentService.drop(principal, enrollmentId));
    }
}
