package com.eduhub.enrollment.api.dto.request;

import com.eduhub.enrollment.application.exception.EnrollmentException;
import com.eduhub.shared.common.FieldErrorDetail;
import com.eduhub.shared.exception.ErrorCode;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UpdateProcessScoresRequest {
    @NotNull
    @Size(min = 1, max = 1000)
    private List<UpdateProcessScoreRequest> students;

    @JsonAnySetter
    public void rejectUnknownField(String field, Object fieldValue) {
        throw new EnrollmentException(
                ErrorCode.VALIDATION_ERROR,
                List.of(new FieldErrorDetail(field, "Trường không được phép cập nhật: " + field)));
    }
}
