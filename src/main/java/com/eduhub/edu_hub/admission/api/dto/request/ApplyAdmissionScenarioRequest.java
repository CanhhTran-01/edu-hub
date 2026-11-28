package com.eduhub.edu_hub.admission.api.dto.request;

import com.eduhub.edu_hub.admission.application.exception.AdmissionApplicantException;
import com.eduhub.edu_hub.shared.common.FieldErrorDetail;
import com.eduhub.edu_hub.shared.exception.ErrorCode;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonCreator;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Chọn số lớp từ kịch bản của revision hiện hành; chỉ tiêu và phân bổ luôn do BE tính lại. */
@Getter
@Builder
@NoArgsConstructor
// Giữ đường đọc qua setter để kiểm tra token JSON gốc, tránh ép chuỗi hoặc số thập phân qua constructor.
@AllArgsConstructor(onConstructor_ = @JsonCreator(mode = JsonCreator.Mode.DISABLED))
public class ApplyAdmissionScenarioRequest {
    @NotNull
    @Min(0)
    private Long expectedRevision;

    @NotNull
    @Min(1)
    @Max(99)
    private Integer classCount;

    public void setExpectedRevision(Object expectedRevision) {
        if (expectedRevision != null && !(expectedRevision instanceof Integer || expectedRevision instanceof Long))
            throw invalidField("expectedRevision", "Revision phải là số nguyên JSON không âm");
        this.expectedRevision = expectedRevision == null ? null : ((Number) expectedRevision).longValue();
    }

    public void setClassCount(Object classCount) {
        if (classCount != null && !(classCount instanceof Integer))
            throw invalidField("classCount", "Số lớp phải là số nguyên JSON từ 1 đến 99");
        this.classCount = (Integer) classCount;
    }

    @JsonAnySetter
    public void rejectUnsupportedField(String field, Object ignoredFieldValue) {
        throw invalidField(field, "Trường không được phép khi chọn kịch bản: " + field);
    }

    private AdmissionApplicantException invalidField(String field, String message) {
        return new AdmissionApplicantException(
                ErrorCode.VALIDATION_ERROR, List.of(new FieldErrorDetail(field, message)));
    }
}
