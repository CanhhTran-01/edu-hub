package com.eduhub.curriculum.application.exception;

import com.eduhub.shared.exception.BaseException;
import com.eduhub.shared.exception.ErrorCode;

public class StudentCurriculumException extends BaseException {
    public StudentCurriculumException(ErrorCode errorCode) {
        super(errorCode);
    }
}
