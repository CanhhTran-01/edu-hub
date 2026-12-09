package com.eduhub.people.domain.policy;

import com.eduhub.people.application.exception.ProfileCreationException;
import com.eduhub.shared.exception.ErrorCode;

/** Ghép mã khóa từ STT đã được cấp, không suy STT từ năm học hoặc số lượng bản ghi. */
public final class CohortCreationPolicy {
    public static final int MAXIMUM_COHORT_SEQUENCE = 99;

    private CohortCreationPolicy() {}

    // Service tuần tự hóa việc cấp STT trong cùng transaction; số đã dùng kể cả xóa mềm vẫn được giữ.
    public static String generateCohortCode(int cohortSequence) {
        if (cohortSequence < 1 || cohortSequence > MAXIMUM_COHORT_SEQUENCE)
            throw new ProfileCreationException(ErrorCode.INVALID_STUDENT_CODE_COHORT);
        return "K" + cohortSequence;
    }
}
