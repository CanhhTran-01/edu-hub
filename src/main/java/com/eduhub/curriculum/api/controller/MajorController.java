package com.eduhub.curriculum.api.controller;

import com.eduhub.curriculum.api.dto.response.MajorResponse;
import com.eduhub.curriculum.application.service.MajorQueryService;
import com.eduhub.shared.common.ApiResponse;
import com.eduhub.shared.common.ApiResponseFactory;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/majors")
@RequiredArgsConstructor
public class MajorController {
    private final ApiResponseFactory apiResponseFactory;
    private final MajorQueryService majorQueryService;

    @GetMapping
    public ApiResponse<List<MajorResponse>> findMajors() {
        return apiResponseFactory.success(majorQueryService.findMajors());
    }
}
