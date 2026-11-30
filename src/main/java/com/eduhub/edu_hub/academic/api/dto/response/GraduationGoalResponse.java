package com.eduhub.edu_hub.academic.api.dto.response;

import com.eduhub.edu_hub.academic.domain.enums.GraduationGoalStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Builder;

/** Phân tích GPA trên kế hoạch đã xác định, không xác nhận đủ mọi điều kiện tốt nghiệp. */
@Builder(toBuilder = true)
public record GraduationGoalResponse(
        GraduationGoalStatus status,
        Long curriculumId,
        boolean historyComplete,
        BigDecimal targetGpa,
        BigDecimal cumulativeGpa,
        Integer currentGradedCredits,
        Integer requiredGraduationCredits,
        List<String> electiveCourseReferences,
        boolean electiveSelectionConfirmed,
        List<String> pendingElectiveCourseReferences,
        List<ElectiveCourseResponse> availableElectiveCourses,
        List<RemainingCourseResponse> remainingCourses,
        Integer remainingCredits,
        Integer projectedGradedCredits,
        BigDecimal requiredAverageGrade4,
        BigDecimal maximumGrade4,
        BigDecimal maximumPossibleGpa,
        Boolean meetsTargetAtMaximum,
        LocalDateTime calculatedAt,
        String scopeNotice,
        String message) {

    public record ElectiveCourseResponse(Long subjectId, String subjectCode, String subjectName, int credits) {}

    public record RemainingCourseResponse(
            Long subjectId,
            String subjectCode,
            String subjectName,
            String subjectType,
            int credits,
            Long registeredEnrollmentId,
            Long replacedEnrollmentId,
            Integer replacedCredits,
            BigDecimal replacedGrade4) {}
}
