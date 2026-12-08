package com.eduhub.enrollment.api.dto.response;

import com.eduhub.curriculum.api.dto.response.SubjectSimpleResponse;
import com.eduhub.curriculum.domain.enums.SubjectType;
import com.eduhub.enrollment.domain.enums.RegistrationPeriodStatus;
import java.time.LocalDate;
import java.util.List;

public record StudentRegistrationPageResponse(
        RegistrationPeriodStatus status,
        RegistrationSemesterResponse semester,
        Integer registeredCredits,
        Integer minimumCredits,
        Integer maximumCredits,
        List<String> warnings,
        EnrollmentScopeResponse scope,
        List<RegistrationSubjectResponse> neededSubjects,
        List<RegistrationSubjectResponse> advanceSubjects,
        List<RegisteredClassResponse> enrollments) {

    public record RegistrationSemesterResponse(
            Long semesterId, String semesterName, LocalDate registrationStart, LocalDate registrationEnd) {}

    public record RegistrationSubjectResponse(
            Long subjectId,
            String subjectCode,
            String subjectName,
            int credits,
            SubjectType subjectType,
            boolean prerequisitesMet,
            List<SubjectSimpleResponse> missingPrerequisites,
            List<RegistrationClassResponse> classes) {}

    public record RegistrationClassResponse(
            Long moduleClassId,
            String moduleClassCode,
            String lecturerName,
            int remainingSeats,
            Long enrollmentId) {}

    public record RegisteredClassResponse(
            Long enrollmentId,
            Long subjectId,
            String subjectCode,
            String subjectName,
            Long moduleClassId,
            String moduleClassCode,
            int credits,
            String lecturerName) {}
}
