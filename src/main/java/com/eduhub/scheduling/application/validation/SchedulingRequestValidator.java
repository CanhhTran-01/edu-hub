package com.eduhub.scheduling.application.validation;

import com.eduhub.shared.exception.BaseException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.util.Set;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Áp dụng ràng buộc DTO cho lời gọi Java trực tiếp, gồm request lồng nhau do luồng xếp lịch tạo. */
@Component
@RequiredArgsConstructor
public class SchedulingRequestValidator {
    private final Validator validator;

    public void requireValidRequest(Object request, Supplier<? extends BaseException> invalidRequest) {
        if (!isValidRequest(request)) throw invalidRequest.get();
    }

    public boolean isValidRequest(Object request) {
        return request != null && findViolations(request).isEmpty();
    }

    public boolean isValidField(Object request, String field) {
        return request != null && validator.validateProperty(request, field).isEmpty();
    }

    public Set<ConstraintViolation<Object>> findViolations(Object request) {
        return validator.validate(request);
    }
}
