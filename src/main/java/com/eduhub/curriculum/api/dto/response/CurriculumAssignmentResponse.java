package com.eduhub.curriculum.api.dto.response;

import com.eduhub.curriculum.domain.enums.TrainingType;

public record CurriculumAssignmentResponse(
        Long curriculumId, String curriculumCode, Long majorId, Long cohortId, TrainingType trainingType) {}
