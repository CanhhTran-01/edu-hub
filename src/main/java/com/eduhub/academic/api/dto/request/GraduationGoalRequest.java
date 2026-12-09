package com.eduhub.academic.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Kế hoạch tự chọn đã nói rõ trong hội thoại; curriculumId đối chiếu do server lấy từ context trước. */
public record GraduationGoalRequest(
        Long expectedCurriculumId,
        @NotNull @Size(max = MAXIMUM_ELECTIVE_REFERENCES)
                List<@NotBlank @Size(max = 255) String> electiveCourseReferences,
        boolean electiveSelectionConfirmed) {
    public static final int MAXIMUM_ELECTIVE_REFERENCES = 100;
}
