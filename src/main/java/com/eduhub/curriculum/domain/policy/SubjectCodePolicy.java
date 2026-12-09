package com.eduhub.curriculum.domain.policy;

import com.eduhub.curriculum.application.exception.SubjectException;
import com.eduhub.shared.common.TextsNormalizer;
import com.eduhub.shared.exception.ErrorCode;
import java.util.Locale;

/** Ghép chữ viết tắt của tên học phần với STT chung, tối thiểu bốn chữ số. Mã độc lập với ngành và khóa. */
public final class SubjectCodePolicy {
    private static final String FALLBACK_SUBJECT_CODE_PREFIX = "HP";

    private SubjectCodePolicy() {}

    public static String generateCode(String subjectName, Long subjectSequence) {
        if (subjectSequence == null || subjectSequence < 1) throw new SubjectException(ErrorCode.UNEXPECTED_ERROR);
        String subjectInitials = TextsNormalizer.extractAsciiInitials(subjectName);
        String subjectCodePrefix = subjectInitials.isEmpty() ? FALLBACK_SUBJECT_CODE_PREFIX : subjectInitials;
        return String.format(Locale.ROOT, "%s%04d", subjectCodePrefix, subjectSequence);
    }
}
