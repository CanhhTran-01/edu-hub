package com.eduhub.admission.application.exception;

import com.eduhub.shared.exception.BaseException;
import com.eduhub.shared.exception.ErrorCode;

/** Lỗi điều kiện xác nhận hoặc lưu kết quả nhập học của từng hồ sơ. */
public class AdmissionEnrollmentException extends BaseException {
    public AdmissionEnrollmentException(ErrorCode errorCode) {
        super(errorCode);
    }
}
