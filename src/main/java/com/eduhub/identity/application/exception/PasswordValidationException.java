package com.eduhub.identity.application.exception;

import com.eduhub.shared.common.FieldErrorDetail;
import com.eduhub.shared.exception.ErrorCode;
import java.util.List;
import lombok.Getter;

@Getter
public class PasswordValidationException extends IdentityAuthenticationException {
    private final List<FieldErrorDetail> errors;

    public PasswordValidationException(List<FieldErrorDetail> errors) {
        super(ErrorCode.VALIDATION_ERROR);
        this.errors = List.copyOf(errors);
    }
}
