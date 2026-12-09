package com.eduhub.people.domain.policy;

import com.eduhub.curriculum.domain.enums.TrainingType;
import com.eduhub.people.application.exception.ProfileCreationException;
import com.eduhub.people.domain.model.AdministrativeClass;
import com.eduhub.shared.exception.ErrorCode;

/** Kiểm tra lớp hành chính khớp phạm vi hồ sơ sinh viên cần tạo. */
public final class StudentClassScopePolicy {
    private StudentClassScopePolicy() {}

    public static void requireMatchingClassScope(
            AdministrativeClass administrativeClass, Long majorId, Long cohortId, TrainingType trainingType) {
        if (administrativeClass.getMajorId() == null
                || !administrativeClass.getMajorId().equals(majorId)
                || administrativeClass.getCohort() == null
                || administrativeClass.getCohort().isDeleted()
                || !administrativeClass.getCohort().getId().equals(cohortId)
                || administrativeClass.getTrainingType() != trainingType) {
            throw new ProfileCreationException(ErrorCode.STUDENT_CLASS_MISMATCH);
        }
    }
}
