package com.eduhub.academic.application.exception;

import com.eduhub.shared.exception.BaseException;
import com.eduhub.shared.exception.ErrorCode;

public class StudentAcademicException extends BaseException {
    public StudentAcademicException(ErrorCode errorCode) {
        super(errorCode);
    }
}
