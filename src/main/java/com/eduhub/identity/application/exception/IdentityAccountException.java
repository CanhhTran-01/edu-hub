package com.eduhub.identity.application.exception;

import com.eduhub.shared.exception.BaseException;
import com.eduhub.shared.exception.ErrorCode;

/** Lỗi nghiệp vụ khi cấp, tra cứu hoặc quản trị tài khoản thuộc Identity. */
public class IdentityAccountException extends BaseException {
    public IdentityAccountException(ErrorCode errorCode) {
        super(errorCode);
    }
}
