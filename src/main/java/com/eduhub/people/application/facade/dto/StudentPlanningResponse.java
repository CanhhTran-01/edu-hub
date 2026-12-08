package com.eduhub.people.application.facade.dto;

import com.eduhub.curriculum.domain.enums.TrainingType;
import com.eduhub.people.domain.enums.StudentActivityStatus;

public record StudentPlanningResponse(
        Long id,
        String studentCode,
        Long majorId,
        Long cohortId,
        TrainingType trainingType,
        Integer admissionYear,
        StudentActivityStatus activityStatus) {}
