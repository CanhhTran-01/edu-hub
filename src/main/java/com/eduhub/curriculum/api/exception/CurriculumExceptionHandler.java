package com.eduhub.curriculum.api.exception;

import com.eduhub.curriculum.application.exception.SubjectException;
import com.eduhub.curriculum.api.controller.SubjectController;
import com.eduhub.curriculum.api.dto.response.SubjectSimpleResponse;
import com.eduhub.curriculum.application.exception.PrerequisiteCycleException;
import com.eduhub.curriculum.application.exception.StudentCurriculumException;
import com.eduhub.curriculum.application.exception.SubjectHasDependentsException;
import com.eduhub.shared.common.ApiResponse;
import com.eduhub.shared.common.ApiResponseFactory;
import com.eduhub.shared.common.FieldErrorDetail;
import com.eduhub.shared.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(basePackageClasses = SubjectController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class CurriculumExceptionHandler {
    private final ApiResponseFactory apiResponseFactory;

    @ExceptionHandler(StudentCurriculumException.class)
    public ResponseEntity<ApiResponse<Void>> handleStudentCurriculum(
            StudentCurriculumException exception, HttpServletRequest request) {
        var error = exception.getErrorCode();
        return ResponseEntity.status(error.getHttpStatus())
                .body(apiResponseFactory.error(error, request.getRequestURI()));
    }

    @ExceptionHandler(SubjectException.class)
    public ResponseEntity<ApiResponse<Void>> handleSubject(
            SubjectException exception,
            HttpServletRequest request) {
        var error = exception.getErrorCode();
        return ResponseEntity.status(error.getHttpStatus())
                .body(apiResponseFactory.error(error, request.getRequestURI()));
    }

    @ExceptionHandler(PrerequisiteCycleException.class)
    public ResponseEntity<ApiResponse<Void>> handlePrerequisiteCycle(
            PrerequisiteCycleException exception, HttpServletRequest request) {
        String cycle = exception.getCycle().stream()
                .map(SubjectSimpleResponse::getSubjectCode)
                .collect(Collectors.joining(" → "));

        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(apiResponseFactory
                        .<Void>builder()
                        .success(false)
                        .code(ErrorCode.PREREQUISITE_CYCLE.getCode())
                        .message("Phát hiện chu trình tiên quyết: " + cycle)
                        .path(request.getRequestURI())
                        .build());
    }

    @ExceptionHandler(SubjectHasDependentsException.class)
    public ResponseEntity<ApiResponse<Void>> handleSubjectHasDependents(
            SubjectHasDependentsException exception, HttpServletRequest request) {
        var errors = exception.getDependentSubjects().stream()
                .map(subject ->
                        new FieldErrorDetail("requiredBy", subject.getSubjectCode() + " - " + subject.getSubjectName()))
                .toList();
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(apiResponseFactory
                        .<Void>builder()
                        .success(false)
                        .code(ErrorCode.SUBJECT_IN_USE.getCode())
                        .message("Học phần là tiên quyết của học phần đang sử dụng. Hãy gỡ ràng buộc tại UC-21 trước.")
                        .errors(errors)
                        .path(request.getRequestURI())
                        .build());
    }
}
