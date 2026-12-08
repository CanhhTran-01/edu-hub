package com.eduhub.academic.application.exception;

import com.eduhub.shared.common.FieldErrorDetail;
import com.eduhub.shared.exception.BaseException;
import com.eduhub.shared.exception.ErrorCode;
import java.util.List;
import lombok.Getter;

@Getter
public class GpaSimulationException extends BaseException {
    private final List<FieldErrorDetail> fieldErrors;

    public GpaSimulationException(ErrorCode errorCode) {
        super(errorCode);
        this.fieldErrors = List.of();
    }

    public GpaSimulationException(ErrorCode errorCode, Throwable cause) {
        this(errorCode);
        initCause(cause);
    }

    public GpaSimulationException(ErrorCode errorCode, String field, String message) {
        super(errorCode);
        this.fieldErrors = List.of(new FieldErrorDetail(field, message));
    }
}
