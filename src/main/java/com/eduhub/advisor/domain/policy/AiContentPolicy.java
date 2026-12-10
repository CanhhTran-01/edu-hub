package com.eduhub.advisor.domain.policy;

import java.text.Normalizer;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/** Chuẩn hóa và kiểm tra thuần; đây là lớp chắn mẫu nhạy cảm rõ ràng, không thay việc Admin kiểm duyệt tài liệu. */
public final class AiContentPolicy {
    private static final Pattern CITIZEN_ID = Pattern.compile("(?<![\\p{L}\\p{N}])\\d{12}(?![\\p{L}\\p{N}])");
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w.-]+\\.[A-Za-z]{2,}");
    private static final Pattern SECRET =
            Pattern.compile("(?iu)(mật\\s*khẩu|password|api[-_ ]?key|access[-_ ]?token|secret)\\s*[:=]\\s*\\S+");
    private static final Pattern CITATION = Pattern.compile("\\[K([^]\\r\\n]*)(])?");
    private static final Pattern NUMERIC_LITERAL = Pattern.compile("\\p{Nd}+(?:[.,]\\p{Nd}+)?");
    private static final String GRADE_LETTER = "(?<![\\p{L}\\p{N}_+＋-])([ABCDF](?:\\h*[+＋])?+)(?![\\p{L}\\p{N}_+＋-])";
    private static final Pattern GRADE_LETTER_MENTION = Pattern.compile("(?iu)" + GRADE_LETTER);
    // Dùng ranh giới từ Unicode để nhận được cụm bắt đầu bằng chữ đ, như “để đạt”.
    private static final Pattern EXPLICIT_EXAM_GRADE_TARGET =
            Pattern.compile("(?iU)\\b(?:để đạt|(?<!không )(?:muốn|cần)(?: đạt)?|mục tiêu|^đạt)(?:\\s+là)?[\\s:=]+"
                    + "(?:(?:được|từ|ít nhất|mức|điểm(?: chữ)?)\\s+)*[\"'`“‘(]?"
                    + GRADE_LETTER);

    private AiContentPolicy() {}

    public static String normalizeQuestion(String question) {
        return Normalizer.normalize(question, Normalizer.Form.NFC)
                .replaceAll("\\s+", " ")
                .trim();
    }

    public static String redactPromptText(String text) {
        String normalizedText = Normalizer.normalize(text, Normalizer.Form.NFC);
        return SECRET.matcher(CITIZEN_ID
                        .matcher(EMAIL.matcher(normalizedText).replaceAll("[đã ẩn email]"))
                        .replaceAll("[đã ẩn định danh]"))
                .replaceAll("[đã ẩn thông tin xác thực]");
    }

    public static boolean containsSensitiveDocumentContent(String text) {
        return CITIZEN_ID.matcher(text).find() || SECRET.matcher(text).find();
    }

    /** Phát hiện giá trị số do model thêm vào, đồng nhất dấu phẩy và dấu chấm thập phân khi đối chiếu. */
    public static boolean hasNumbersAbsentFrom(String text, String suppliedText) {
        Set<String> suppliedNumbers = new HashSet<>();
        NUMERIC_LITERAL
                .matcher(suppliedText)
                .results()
                .forEach(match -> suppliedNumbers.add(match.group().replace(',', '.')));
        return NUMERIC_LITERAL
                .matcher(text)
                .results()
                .anyMatch(match -> !suppliedNumbers.contains(match.group().replace(',', '.')));
    }

    /** Chỉ lấy mục tiêu nêu trực tiếp trong câu mới nhất khi câu đó có một mức điểm chữ duy nhất. */
    public static String findExplicitExamTargetGradeLetter(String question) {
        var targetMention = EXPLICIT_EXAM_GRADE_TARGET.matcher(question);
        if (!targetMention.find()) return null;

        String targetGradeLetter = normalizeGradeLetterMention(targetMention);
        // Câu so sánh nhiều mức cần để Agent xử lý theo ngữ cảnh, không ép tính một mức.
        boolean mentionsDifferentGrade = GRADE_LETTER_MENTION
                .matcher(question)
                .results()
                .map(AiContentPolicy::normalizeGradeLetterMention)
                .anyMatch(gradeLetter -> !gradeLetter.equals(targetGradeLetter));
        return mentionsDifferentGrade ? null : targetGradeLetter;
    }

    private static String normalizeGradeLetterMention(MatchResult gradeMention) {
        return gradeMention.group(1).replaceAll("\\h+", "").replace('＋', '+').toUpperCase(Locale.ROOT);
    }

    /** Nhận xét định tính đi kèm số liệu do BE dựng; nội dung không hợp lệ được bỏ, không sửa số của model. */
    public static String normalizeAcademicComment(String comment, int maximumCharacters) {
        if (comment == null
                || comment.isBlank()
                || comment.length() > maximumCharacters
                || comment.codePoints().anyMatch(Character::isDigit)
                || comment.contains("```")
                || comment.contains("<")
                || comment.contains(">")) return null;
        return normalizeQuestion(redactPromptText(comment));
    }

    /** Chỉ dùng sau khi đối chiếu mã trích dẫn. BE sẽ đính kèm các nguồn đã xác minh vào câu trả lời. */
    public static String normalizeRegulatoryComment(String comment, int maximumCharacters) {
        if (comment == null || comment.length() > maximumCharacters) return null;
        return normalizeAcademicComment(CITATION.matcher(comment).replaceAll(""), maximumCharacters);
    }

    public static boolean hasCitationMarker(String content) {
        return content != null && CITATION.matcher(content).find();
    }

    /** Một mã sai định dạng hoặc ngoài tập đoạn đã cấp làm mất căn cứ của toàn bộ câu trả lời tri thức. */
    public static Set<Long> findVerifiedCitationIds(String content, Set<Long> suppliedChunkIds) {
        if (content == null || content.isBlank() || suppliedChunkIds.isEmpty()) return Set.of();
        var citedChunkIds = new HashSet<Long>();
        var matcher = CITATION.matcher(content);
        while (matcher.find()) {
            if (matcher.group(2) == null) return Set.of();
            try {
                String citationId = matcher.group(1);
                long chunkId = Long.parseLong(citationId);
                if (chunkId <= 0 || !Long.toString(chunkId).equals(citationId) || !suppliedChunkIds.contains(chunkId))
                    return Set.of();
                citedChunkIds.add(chunkId);
            } catch (NumberFormatException exception) {
                return Set.of();
            }
        }
        return Set.copyOf(citedChunkIds);
    }
}
