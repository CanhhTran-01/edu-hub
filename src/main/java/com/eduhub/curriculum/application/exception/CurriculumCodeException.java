package com.eduhub.curriculum.application.exception;

import com.eduhub.shared.exception.BaseException;
import com.eduhub.shared.exception.ErrorCode;

/** Lỗi thành phần đầu vào khi cấp mã CTĐT. */
public class CurriculumCodeException extends BaseException {
    public CurriculumCodeException() {
        super(ErrorCode.VALIDATION_ERROR);
    }
}
