package com.eduhub.academic.api.controller;

import com.eduhub.academic.api.dto.response.*;
import com.eduhub.academic.api.dto.response.StudentAcademicOverviewResponse;
import com.eduhub.academic.api.dto.response.StudentSemesterRegistrationResponse;
import com.eduhub.academic.api.dto.response.StudentTranscriptResponse;
import com.eduhub.academic.application.service.StudentAcademicQueryService;
import com.eduhub.shared.common.ApiResponse;
import com.eduhub.shared.common.ApiResponseFactory;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/students/me/academic")
public class StudentAcademicController {
    private final ApiResponseFactory apiResponseFactory;
    private final StudentAcademicQueryService studentAcademicQueryService;

    @GetMapping
    public ResponseEntity<ApiResponse<StudentAcademicOverviewResponse>> findMyAcademicOverview(
            @AuthenticationPrincipal Jwt principal) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(apiResponseFactory.success(studentAcademicQueryService.findMyAcademicOverview(principal)));
    }

    @GetMapping("/transcript")
    public ResponseEntity<ApiResponse<StudentTranscriptResponse>> findMyTranscript(
            @AuthenticationPrincipal Jwt principal, @RequestParam(required = false) @Positive Long semesterId) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(apiResponseFactory.success(studentAcademicQueryService.findMyTranscript(principal, semesterId)));
    }

    @GetMapping("/registration")
    public ResponseEntity<ApiResponse<StudentSemesterRegistrationResponse>> findMySemesterRegistrations(
            @AuthenticationPrincipal Jwt principal, @RequestParam @Positive Long semesterId) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(apiResponseFactory.success(
                        studentAcademicQueryService.findMySemesterRegistrations(principal, semesterId)));
    }
}
