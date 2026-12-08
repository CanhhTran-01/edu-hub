package com.eduhub.identity.api.exception;

import com.eduhub.identity.api.controller.AuthController;
import com.eduhub.identity.application.exception.IdentityAccountException;
import com.eduhub.identity.application.exception.IdentityAuthenticationException;
import com.eduhub.identity.application.exception.PasswordValidationException;
import com.eduhub.shared.common.ApiResponse;
import com.eduhub.shared.common.ApiResponseFactory;
import com.eduhub.shared.exception.BaseException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(basePackageClasses = AuthController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class IdentityExceptionHandler {
    private final ApiResponseFactory apiResponseFactory;

    @ExceptionHandler(PasswordValidationException.class)
    public ResponseEntity<ApiResponse<Void>> handlePasswordValidation(
            PasswordValidationException exception, HttpServletRequest request) {
        return ResponseEntity.badRequest()
                .body(apiResponseFactory.validationError(exception.getErrors(), request.getRequestURI()));
    }

    @ExceptionHandler({IdentityAuthenticationException.class, IdentityAccountException.class})
    public ResponseEntity<ApiResponse<Void>> handleIdentityException(
            BaseException exception, HttpServletRequest request) {
        return ResponseEntity.status(exception.getErrorCode().getHttpStatus())
                .body(apiResponseFactory.error(exception.getErrorCode(), request.getRequestURI()));
    }
}
