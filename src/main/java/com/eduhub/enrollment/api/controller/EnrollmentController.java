package com.eduhub.enrollment.api.controller;

import com.eduhub.enrollment.api.dto.request.RegisterModuleClassRequest;
import com.eduhub.enrollment.api.dto.response.*;
import com.eduhub.enrollment.api.dto.response.EnrollmentRegistrationOptionsResponse;
import com.eduhub.enrollment.api.dto.response.EnrollmentRegistrationResponse;
import com.eduhub.enrollment.api.dto.response.StudentRegistrationPageResponse;
import com.eduhub.enrollment.api.dto.response.StudentRegistrationScheduleOptionsResponse;
import com.eduhub.enrollment.application.service.EnrollmentApplicationService;
import com.eduhub.shared.common.ApiResponse;
import com.eduhub.shared.common.ApiResponseFactory;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/students/me")
@RequiredArgsConstructor
public class EnrollmentController {
    private final ApiResponseFactory apiResponseFactory;
    private final EnrollmentApplicationService enrollmentService;

    @GetMapping("/registration")
    public ResponseEntity<ApiResponse<StudentRegistrationPageResponse>> findRegistrationPage(
            @AuthenticationPrincipal Jwt principal) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(apiResponseFactory.success(enrollmentService.findRegistrationPage(principal)));
    }

    @GetMapping("/registration/schedule-options")
    public ResponseEntity<ApiResponse<StudentRegistrationScheduleOptionsResponse>> findRegistrationScheduleOptions(
            @AuthenticationPrincipal Jwt principal) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(apiResponseFactory.success(enrollmentService.findRegistrationScheduleOptions(principal)));
    }

    @GetMapping("/semesters/{semesterId}/registration")
    public ApiResponse<EnrollmentRegistrationOptionsResponse> findSemesterRegistrationOptions(
            @AuthenticationPrincipal Jwt principal, @PathVariable Long semesterId) {
        return apiResponseFactory.success(enrollmentService.findSemesterRegistrationOptions(principal, semesterId));
    }

    @PostMapping("/enrollments")
    public ApiResponse<EnrollmentRegistrationResponse> registerModuleClass(
            @AuthenticationPrincipal Jwt principal, @Valid @RequestBody RegisterModuleClassRequest request) {
        return apiResponseFactory.success(enrollmentService.registerModuleClass(principal, request));
    }

    @PostMapping("/enrollments/{enrollmentId}/drop")
    public ApiResponse<EnrollmentRegistrationResponse> dropEnrollment(
            @AuthenticationPrincipal Jwt principal, @PathVariable Long enrollmentId) {
        return apiResponseFactory.success(enrollmentService.dropEnrollment(principal, enrollmentId));
    }
}
