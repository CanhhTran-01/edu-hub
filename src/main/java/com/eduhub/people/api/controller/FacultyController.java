package com.eduhub.people.api.controller;

import com.eduhub.people.api.dto.response.FacultyResponse;
import com.eduhub.people.application.service.FacultyQueryService;
import com.eduhub.shared.common.ApiResponse;
import com.eduhub.shared.common.ApiResponseFactory;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/faculties")
@RequiredArgsConstructor
public class FacultyController {
    private final ApiResponseFactory apiResponseFactory;
    private final FacultyQueryService facultyQueryService;

    @GetMapping
    public ApiResponse<List<FacultyResponse>> findFaculties() {
        return apiResponseFactory.success(facultyQueryService.findFaculties());
    }
}
