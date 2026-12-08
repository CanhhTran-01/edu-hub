package com.eduhub.people.api.dto.response;

import com.eduhub.curriculum.domain.enums.TrainingType;
import com.eduhub.people.domain.enums.StudentActivityStatus;

public record EnrollmentStudentResponse(
        Long studentId,
        String studentCode,
        String fullName,
        Long majorId,
        Long cohortId,
        TrainingType trainingType,
        Integer admissionYear,
        StudentActivityStatus activityStatus) {}
