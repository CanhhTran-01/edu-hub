package com.eduhub.scheduling.application.exception;

import com.eduhub.shared.exception.BaseException;
import com.eduhub.shared.exception.ErrorCode;

/** Lỗi mở, quản lý lớp học phần và dữ liệu phục vụ tính nhu cầu mở lớp. */
public class ModuleClassException extends BaseException {
    public ModuleClassException(ErrorCode errorCode) {
        super(errorCode);
    }
}
