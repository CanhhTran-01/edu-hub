package com.eduhub.identity.application.exception;

import com.eduhub.shared.exception.BaseException;
import com.eduhub.shared.exception.ErrorCode;

/** Lỗi xác thực tài khoản, token hoặc phiên; giữ mã lỗi để HTTP handler ánh xạ đúng contract. */
public class IdentityAuthenticationException extends BaseException {
    public IdentityAuthenticationException(ErrorCode errorCode) {
        super(errorCode);
    }

    public IdentityAuthenticationException(ErrorCode errorCode, Throwable cause) {
        super(errorCode);
        initCause(cause);
    }
}
