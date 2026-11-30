package com.eduhub.edu_hub.academic.api.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Số liệu thực cho nhận xét học tập; không phải kết quả xét cảnh báo hoặc điều kiện tốt nghiệp. */
public record AcademicProgressResponse(
        boolean historyComplete,
        String scopeNotice,
        BigDecimal cumulativeGpa,
        Integer accumulatedCredits,
        Integer requiredGraduationCredits,
        Integer creditsToRequirement,
        Integer latestFailedCredits,
        int observedRetakenSubjectCount,
        BigDecimal completedSemesterGpaChange,
        List<SemesterProgressResponse> semesters,
        List<FailedCourseResponse> latestFailedCourses,
        LocalDateTime calculatedAt,
        String message) {

    public record SemesterProgressResponse(
            Long semesterId,
            String semesterName,
            LocalDate startDate,
            boolean ended,
            boolean resultsComplete,
            int courseCount,
            int gradedCourseCount,
            int registeredCredits,
            int gradedCredits,
            BigDecimal semesterGpa) {}

    public record FailedCourseResponse(
            Long enrollmentId, Long subjectId, String subjectCode, String subjectName, int credits) {}
}
