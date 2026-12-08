package com.eduhub.admission.application.exception;

import com.eduhub.shared.exception.BaseException;
import com.eduhub.shared.exception.ErrorCode;

/** Lỗi cấu hình, trạng thái, phiên bản hoặc phân bổ của phương án nhập học. */
public class AdmissionPlanException extends BaseException {
    public AdmissionPlanException(ErrorCode errorCode) {
        super(errorCode);
    }
}
