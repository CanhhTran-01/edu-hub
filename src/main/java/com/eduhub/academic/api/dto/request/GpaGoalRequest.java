package com.eduhub.academic.api.dto.request;

import com.eduhub.academic.domain.enums.CourseGradeComparison;
import com.eduhub.shared.common.TextsNormalizer;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Đầu vào facade: AI truyền điều kiện; kỳ, mục tiêu và danh tính vẫn do BE xác định. */
public record GpaGoalRequest(
        @NotNull String snapshotRef,
        @NotNull List<@NotNull @Valid CourseGradeConditionRequest> existingConditions,
        @NotNull List<@NotNull @Valid CourseGradeConditionRequest> conditionChanges) {
    public static final int MAXIMUM_CONDITIONS = 1000;

    @AssertTrue(message = "Tổng số điều kiện GPA đang có và điều kiện thay đổi vượt giới hạn.")
    @JsonIgnore
    public boolean isConditionCountWithinLimit() {
        return existingConditions == null
                || conditionChanges == null
                || (long) existingConditions.size() + conditionChanges.size() <= MAXIMUM_CONDITIONS;
    }

    /** Các thay đổi cùng một lượt học thay toàn bộ điều kiện cũ của lượt đó, rồi được giao với nhau. */
    public record CourseGradeConditionRequest(
            @Size(max = 255) String courseReference,
            @Positive Long enrollmentId,
            @NotNull CourseGradeComparison comparison,
            @Size(max = 10) String gradeLetter) {

        @AssertTrue(message = "Cần tên hoặc mã môn khi chưa có ID lượt đăng ký.")
        @JsonIgnore
        public boolean isCourseIdentified() {
            return enrollmentId != null
                    || !TextsNormalizer.normalizeKey(courseReference).isEmpty();
        }

        @AssertTrue(message = "Cần mức điểm chữ cho điều kiện GPA.")
        @JsonIgnore
        public boolean isGradeLetterPresentWhenRequired() {
            return comparison == null
                    || comparison == CourseGradeComparison.REMOVE
                    || !TextsNormalizer.normalizeKey(gradeLetter).isEmpty();
        }
    }
}
