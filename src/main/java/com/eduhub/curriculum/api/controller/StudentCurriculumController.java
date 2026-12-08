package com.eduhub.curriculum.api.controller;

import com.eduhub.curriculum.api.dto.response.StudentCurriculumResponse;
import com.eduhub.curriculum.application.service.StudentCurriculumQueryService;
import com.eduhub.shared.common.ApiResponse;
import com.eduhub.shared.common.ApiResponseFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/students/me/curriculum")
public class StudentCurriculumController {
    private final ApiResponseFactory apiResponseFactory;
    private final StudentCurriculumQueryService studentCurriculumQueryService;

    @GetMapping
    public ResponseEntity<ApiResponse<StudentCurriculumResponse>> findMyCurriculum(
            @AuthenticationPrincipal Jwt principal) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(apiResponseFactory.success(studentCurriculumQueryService.findMyCurriculum(principal)));
    }
}
