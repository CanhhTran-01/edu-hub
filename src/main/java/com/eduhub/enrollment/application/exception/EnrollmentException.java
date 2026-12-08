package com.eduhub.enrollment.application.exception;

import com.eduhub.shared.common.FieldErrorDetail;
import com.eduhub.shared.exception.BaseException;
import com.eduhub.shared.exception.ErrorCode;
import java.util.List;
import lombok.Getter;

/** Lỗi điều kiện đăng ký, dữ liệu nguồn hoặc cấu hình của module Enrollment. */
@Getter
public class EnrollmentException extends BaseException {
    private final List<FieldErrorDetail> errors;

    public EnrollmentException(ErrorCode errorCode) {
        this(errorCode, List.of());
    }

    public EnrollmentException(ErrorCode errorCode, List<FieldErrorDetail> errors) {
        super(errorCode);
        this.errors = List.copyOf(errors);
    }
}
