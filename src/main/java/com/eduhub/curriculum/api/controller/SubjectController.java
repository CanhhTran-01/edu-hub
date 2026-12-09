package com.eduhub.curriculum.api.controller;

import com.eduhub.curriculum.api.dto.request.CreateSubjectRequest;
import com.eduhub.curriculum.api.dto.request.SetPrerequisiteRequest;
import com.eduhub.curriculum.api.dto.request.SubjectActionRequest;
import com.eduhub.curriculum.api.dto.request.SubjectSearchRequest;
import com.eduhub.curriculum.api.dto.request.UpdateSubjectRequest;
import com.eduhub.curriculum.api.dto.response.SubjectResponse;
import com.eduhub.curriculum.application.service.SubjectApplicationService;
import com.eduhub.shared.common.ApiResponse;
import com.eduhub.shared.common.ApiResponseFactory;
import com.eduhub.shared.common.PageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/subjects")
@RequiredArgsConstructor
public class SubjectController {
    private final ApiResponseFactory apiResponseFactory;
    private final SubjectApplicationService subjectApplicationService;

    @GetMapping
    public ApiResponse<PageResponse<SubjectResponse>> searchSubjects(
            @Valid @ModelAttribute SubjectSearchRequest request) {
        PageResponse<SubjectResponse> subjects = subjectApplicationService.searchSubjects(request);
        return apiResponseFactory
                .<PageResponse<SubjectResponse>>builder()
                .success(true)
                .message(subjects.getContent().isEmpty() ? "Không tìm thấy kết quả" : "Success")
                .data(subjects)
                .build();
    }

    @GetMapping("/{id}")
    public ApiResponse<SubjectResponse> requireSubjectById(@PathVariable("id") Long subjectId) {
        return apiResponseFactory.success(subjectApplicationService.requireSubjectById(subjectId));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<SubjectResponse>> createSubject(
            @Valid @RequestBody CreateSubjectRequest request) {
        SubjectResponse subject = subjectApplicationService.createSubject(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(apiResponseFactory
                        .<SubjectResponse>builder()
                        .success(true)
                        .message("Thêm học phần thành công")
                        .data(subject)
                        .build());
    }

    @PutMapping("/{id}")
    public ApiResponse<SubjectResponse> updateSubject(
            @PathVariable("id") Long subjectId, @Valid @RequestBody UpdateSubjectRequest request) {
        SubjectResponse subject = subjectApplicationService.updateSubject(subjectId, request);
        return apiResponseFactory
                .<SubjectResponse>builder()
                .success(true)
                .message("Cập nhật học phần thành công")
                .data(subject)
                .build();
    }

    @PostMapping("/{id}/deactivate")
    public ApiResponse<SubjectResponse> deactivateSubject(
            @PathVariable("id") Long subjectId, @Valid @RequestBody SubjectActionRequest request) {
        SubjectResponse subject = subjectApplicationService.deactivateSubject(subjectId, request);
        return apiResponseFactory
                .<SubjectResponse>builder()
                .success(true)
                .message("Ngừng sử dụng học phần thành công")
                .data(subject)
                .build();
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> deleteSubject(
            @PathVariable("id") Long subjectId, @Valid @RequestBody SubjectActionRequest request) {
        subjectApplicationService.deleteSubject(subjectId, request);
        return apiResponseFactory.successWithMessage("Xóa học phần thành công");
    }

    @PostMapping("/{id}/prerequisites")
    public ApiResponse<SubjectResponse> replaceSubjectPrerequisites(
            @PathVariable("id") Long subjectId, @Valid @RequestBody SetPrerequisiteRequest request) {
        SubjectResponse subject = subjectApplicationService.replaceSubjectPrerequisites(subjectId, request);
        return apiResponseFactory
                .<SubjectResponse>builder()
                .success(true)
                .message("Lưu môn tiên quyết thành công. Ràng buộc trùng (nếu có) được bỏ qua; "
                        + "thay đổi chỉ áp dụng từ thời điểm lưu, không hồi tố dữ liệu đã có.")
                .data(subject)
                .build();
    }
}
