package com.eduhub.scheduling.application.exception;

import com.eduhub.shared.common.FieldErrorDetail;
import com.eduhub.shared.exception.BaseException;
import com.eduhub.shared.exception.ErrorCode;
import java.util.List;
import lombok.Getter;

@Getter
public class TimetableException extends BaseException {
    private final List<FieldErrorDetail> errors;

    public TimetableException(ErrorCode errorCode) {
        this(errorCode, List.of());
    }

    public TimetableException(ErrorCode errorCode, List<FieldErrorDetail> errors) {
        super(errorCode);
        this.errors = List.copyOf(errors);
    }
}
