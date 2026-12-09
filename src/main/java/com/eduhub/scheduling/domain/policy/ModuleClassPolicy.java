package com.eduhub.scheduling.domain.policy;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ModuleClassPolicy {
    private static final Pattern COMPACT_SUBJECT_CODE = Pattern.compile("[A-Za-z][A-Za-z0-9]*");
    private static final int MAXIMUM_THREE_DIGIT_SEQUENCE = 999;

    public static String generateModuleClassCode(Long semesterId, String subjectCode, int classSequence) {
        // Mã môn cũ ngoài dạng chữ và số cần phân cách với ID kỳ và STT lớp.
        if (!COMPACT_SUBJECT_CODE.matcher(subjectCode).matches())
            return String.format(Locale.ROOT, "MC%d-%s-%03d", semesterId, subjectCode, classSequence);

        // Sau 999, dấu phân cách giữ ranh giới giữa phần số của mã môn và STT lớp.
        String sequenceSeparator = classSequence > MAXIMUM_THREE_DIGIT_SEQUENCE ? "-" : "";
        return String.format(Locale.ROOT, "MC%d%s%s%03d", semesterId, subjectCode, sequenceSeparator, classSequence);
    }

    public static String generateModuleClassCode(
            Long semesterId, String subjectCode, int classSequence, Set<String> previewedDraftClassCodes) {
        // Khi áp dụng phương án cũ, giữ mã đã xem trước nếu kỳ, môn và STT tính lại vẫn khớp.
        if (!previewedDraftClassCodes.isEmpty()) {
            String legacyCode = String.format(Locale.ROOT, "MC_%d_%s_%03d", semesterId, subjectCode, classSequence);
            if (previewedDraftClassCodes.contains(legacyCode)) return legacyCode;
        }
        return generateModuleClassCode(semesterId, subjectCode, classSequence);
    }
}
