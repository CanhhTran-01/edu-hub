package com.eduhub.people.api.controller;

import com.eduhub.people.api.dto.request.CreateLecturerRequest;
import com.eduhub.people.api.dto.request.LecturerSearchRequest;
import com.eduhub.people.api.dto.request.UpdateLecturerProfileRequest;
import com.eduhub.people.api.dto.response.CreateLecturerResponse;
import com.eduhub.people.api.dto.response.LecturerDetailResponse;
import com.eduhub.people.api.dto.response.LecturerSimpleResponse;
import com.eduhub.people.application.service.LecturerAdminUpdateService;
import com.eduhub.people.application.service.LecturerApplicationService;
import com.eduhub.people.application.service.LecturerCreationService;
import com.eduhub.shared.common.ApiResponse;
import com.eduhub.shared.common.ApiResponseFactory;
import com.eduhub.shared.common.PageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/lecturers")
@RequiredArgsConstructor
public class AdminLecturerController {
    private final ApiResponseFactory apiResponseFactory;
    private final LecturerApplicationService lecturerApplicationService;
    private final LecturerCreationService lecturerCreationService;
    private final LecturerAdminUpdateService lecturerAdminUpdateService;

    @GetMapping
    public ApiResponse<PageResponse<LecturerSimpleResponse>> search(@Valid LecturerSearchRequest request) {
        PageResponse<LecturerSimpleResponse> lecturers = lecturerApplicationService.search(request);
        return apiResponseFactory
                .<PageResponse<LecturerSimpleResponse>>builder()
                .success(true)
                .message(lecturers.getContent().isEmpty() ? "Không tìm thấy kết quả" : null)
                .data(lecturers)
                .build();
    }

    @GetMapping("/{id}")
    public ApiResponse<LecturerDetailResponse> findById(@PathVariable Long id) {
        return apiResponseFactory.success(lecturerApplicationService.requireLecturerProfile(id));
    }

    @PostMapping
    public ApiResponse<CreateLecturerResponse> create(
            @Valid @RequestBody CreateLecturerRequest request, @AuthenticationPrincipal Jwt authenticatedJwt) {
        return apiResponseFactory.success(lecturerCreationService.createLecturer(authenticatedJwt, request));
    }

    @PutMapping("/{id}")
    public ApiResponse<LecturerDetailResponse> update(
            @PathVariable Long id,
            @Valid @RequestBody UpdateLecturerProfileRequest request,
            @AuthenticationPrincipal Jwt authenticatedJwt) {
        return apiResponseFactory.success(
                lecturerAdminUpdateService.updateLecturerProfile(authenticatedJwt, id, request));
    }
}
