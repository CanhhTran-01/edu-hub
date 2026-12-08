package com.eduhub.academic.api.dto.response;

import com.eduhub.people.api.dto.response.StudentAcademicProfileResponse;
import com.eduhub.scheduling.api.dto.response.SemesterResponse;
import java.math.BigDecimal;
import java.util.List;

public record StudentAcademicOverviewResponse(
        StudentAcademicProfileResponse student,
        SemesterResponse currentSemester,
        List<SemesterResponse> semesters,
        BigDecimal cumulativeGpa,
        BigDecimal currentSemesterGpa,
        Integer accumulatedCredits,
        Integer requiredGraduationCredits,
        Integer currentRegisteredCredits,
        int currentSemesterCourseCount,
        int currentSemesterGradedCourseCount,
        boolean historyComplete,
        int firstSupportedAdmissionYear,
        String scopeNotice) {}
