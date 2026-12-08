package com.eduhub.curriculum.api.dto.response;

import com.eduhub.curriculum.domain.enums.TrainingType;

public record TrainingTypeResponse(TrainingType trainingType, String label, String prefix, boolean hasPrefixMapping) {}
