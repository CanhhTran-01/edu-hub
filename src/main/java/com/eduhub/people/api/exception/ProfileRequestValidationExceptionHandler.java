package com.eduhub.people.api.exception;

import com.eduhub.people.api.controller.AdminLecturerController;
import com.eduhub.people.api.controller.AdminStudentController;
import com.eduhub.people.api.dto.request.LecturerSearchRequest;
import com.eduhub.people.api.dto.request.StudentSearchRequest;
import com.eduhub.shared.common.ApiResponse;
import com.eduhub.shared.common.ApiResponseFactory;
import com.eduhub.shared.common.FieldErrorDetail;
import com.eduhub.shared.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Giữ lỗi 1001 của bộ lọc, kể cả khác biệt giữa sai kiểu tham số và sai ràng buộc tìm kiếm. */
@RestControllerAdvice(assignableTypes = {AdminStudentController.class, AdminLecturerController.class})
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class ProfileRequestValidationExceptionHandler {
    private final ApiResponseFactory apiResponseFactory;

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleInvalidProfileRequest(
            MethodArgumentNotValidException exception, HttpServletRequest request) {
        var bindingResult = exception.getBindingResult();
        Object target = bindingResult.getTarget();
        if (target instanceof StudentSearchRequest || target instanceof LecturerSearchRequest) {
            // Bộ lọc sai ràng buộc từng trả mã 1001 không kèm errors. Lỗi bind sai kiểu vẫn có field errors.
            var bindingErrors = bindingResult.getFieldErrors().stream()
                    .filter(fieldError -> fieldError.isBindingFailure())
                    .map(fieldError -> new FieldErrorDetail(fieldError.getField(), fieldError.getDefaultMessage()))
                    .toList();
            return ResponseEntity.badRequest()
                    .body(
                            bindingErrors.isEmpty()
                                    ? apiResponseFactory.error(ErrorCode.VALIDATION_ERROR, request.getRequestURI())
                                    : apiResponseFactory.validationError(bindingErrors, request.getRequestURI()));
        }

        var fieldErrors = bindingResult.getFieldErrors().stream()
                .map(fieldError -> new FieldErrorDetail(fieldError.getField(), fieldError.getDefaultMessage()))
                .toList();
        return ResponseEntity.badRequest()
                .body(apiResponseFactory.validationError(fieldErrors, request.getRequestURI()));
    }
}
