package com.eduhub.scheduling.application.exception;

import com.eduhub.shared.common.FieldErrorDetail;
import com.eduhub.shared.exception.ErrorCode;
import java.util.List;

public class ModuleClassOpeningException extends ModuleClassConflictException {
    public ModuleClassOpeningException(ErrorCode errorCode, List<FieldErrorDetail> errors) {
        super(errorCode, errors);
    }
}
