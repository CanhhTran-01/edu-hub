package com.eduhub.enrollment.api.dto.request;

import com.eduhub.enrollment.application.exception.EnrollmentException;
import com.eduhub.shared.common.FieldErrorDetail;
import com.eduhub.shared.exception.ErrorCode;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UpdateProcessScoresRequest {
    private List<UpdateProcessScoreRequest> students;

    @JsonAnySetter
    public void rejectUnknownField(String field, Object fieldValue) {
        throw new EnrollmentException(
                ErrorCode.VALIDATION_ERROR,
                List.of(new FieldErrorDetail(field, "Trường không được phép cập nhật: " + field)));
    }
}
