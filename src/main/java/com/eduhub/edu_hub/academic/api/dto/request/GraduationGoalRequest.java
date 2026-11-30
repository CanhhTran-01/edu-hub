package com.eduhub.edu_hub.academic.api.dto.request;

import java.util.List;

/** Kế hoạch tự chọn đã nói rõ trong hội thoại; curriculumId đối chiếu do server lấy từ context trước. */
public record GraduationGoalRequest(
        Long expectedCurriculumId, List<String> electiveCourseReferences, boolean electiveSelectionConfirmed) {
    public static final int MAXIMUM_ELECTIVE_REFERENCES = 100;
}
