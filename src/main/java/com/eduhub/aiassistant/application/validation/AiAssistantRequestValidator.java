package com.eduhub.aiassistant.application.validation;

import com.eduhub.aiassistant.application.exception.AiAssistantException;
import com.eduhub.shared.exception.ErrorCode;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Dùng ràng buộc của DTO khi service được gọi trực tiếp ngoài ranh giới HTTP. */
@Component
@RequiredArgsConstructor
public class AiAssistantRequestValidator {
    private final Validator validator;

    public void validateRequest(Object request) {
        if (hasInvalidFields(request)) {
            throw new AiAssistantException(ErrorCode.VALIDATION_ERROR);
        }
    }

    public void validateRequest(Object request, String errorField, String errorMessage) {
        if (hasInvalidFields(request)) {
            throw new AiAssistantException(ErrorCode.VALIDATION_ERROR, errorField, errorMessage);
        }
    }

    private boolean hasInvalidFields(Object request) {
        return request == null || !validator.validate(request).isEmpty();
    }
}
