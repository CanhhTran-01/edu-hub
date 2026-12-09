package com.eduhub.academic.api.dto.request;

import com.eduhub.academic.domain.enums.PrerequisiteAnalysisScope;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Kỳ và danh tính được lấy phía server; tên/mã môn chỉ chọn phạm vi trong nguồn hiện hành. */
public record PrerequisiteImpactRequest(
        @NotNull PrerequisiteAnalysisScope scope,
        @NotNull @Size(max = MAXIMUM_COURSE_REFERENCES) List<@NotBlank @Size(max = 255) String> courseReferences) {
    public static final int MAXIMUM_COURSE_REFERENCES = 100;

    @AssertTrue(message = "Phạm vi toàn kỳ yêu cầu danh sách tham chiếu môn rỗng.")
    @JsonIgnore
    public boolean isCourseSelectionCompatibleWithScope() {
        return scope != PrerequisiteAnalysisScope.SEMESTER_OVERVIEW
                || courseReferences == null
                || courseReferences.isEmpty();
    }
}
