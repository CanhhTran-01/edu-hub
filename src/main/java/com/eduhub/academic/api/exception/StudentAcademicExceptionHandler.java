package com.eduhub.academic.api.exception;

import com.eduhub.academic.api.controller.StudentAcademicController;
import com.eduhub.academic.application.exception.StudentAcademicException;
import com.eduhub.shared.common.ApiResponse;
import com.eduhub.shared.common.ApiResponseFactory;
import com.eduhub.shared.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

@RestControllerAdvice(assignableTypes = StudentAcademicController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class StudentAcademicExceptionHandler {
    private final ApiResponseFactory apiResponseFactory;

    @ExceptionHandler(StudentAcademicException.class)
    public ResponseEntity<ApiResponse<Void>> handleAcademic(
            StudentAcademicException exception, HttpServletRequest request) {
        var error = exception.getErrorCode();
        return ResponseEntity.status(error.getHttpStatus())
                .body(apiResponseFactory.error(error, request.getRequestURI()));
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiResponse<Void>> handleInvalidQueryParameter(HttpServletRequest request) {
        return ResponseEntity.badRequest()
                .body(apiResponseFactory.error(ErrorCode.VALIDATION_ERROR, request.getRequestURI()));
    }
}
