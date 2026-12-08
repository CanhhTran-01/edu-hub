package com.eduhub.people.application.facade.dto;

import com.eduhub.curriculum.domain.enums.TrainingType;
import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class AdmissionClassInfo {
    Long id;
    String className;
    Long majorId;
    Long cohortId;
    String majorCode;
    String majorName;
    String cohortCode;
    Integer cohortSequence;
    Integer classSequence;
    TrainingType trainingType;
    int minCapacity;
    int maxCapacity;
    int reserveCapacity;
    int lastStudentSequence;
    long currentSize;
    boolean deleted;
}
