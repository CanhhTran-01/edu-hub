package com.eduhub.enrollment.api.dto.response;

public record LearningAttemptResponse(
        long studentId, String subjectCode, int academicYearStart, int semesterNumber, String status) {}
