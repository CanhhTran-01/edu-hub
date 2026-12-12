package com.eduhub.advisor.domain.policy;

import static org.assertj.core.api.Assertions.*;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AiContentPolicyTest {
    @Test
    void extractsOnlyValidReferencesFromSuppliedChunks() {
        assertThat(AiContentPolicy.findVerifiedCitationIds(
                        "Theo quy chế [K12], [K13] và [K12].", Set.of(12L, 13L, 99L)))
                .containsExactlyInAnyOrder(12L, 13L);
        for (String answer : List.of(
                "Theo quy chế [K12] và [K99].",
                "Theo quy chế [K012].",
                "Theo quy chế [K12] và [Kabc].",
                "Theo quy chế [K12] và [K13",
                "Theo quy chế.")) {
            assertThat(AiContentPolicy.findVerifiedCitationIds(answer, Set.of(12L, 13L)))
                    .as(answer)
                    .isEmpty();
        }
        assertThat(AiContentPolicy.findVerifiedCitationIds("Theo quy chế [K12].", Set.of()))
                .isEmpty();
    }

    @Test
    void hidesObviousSensitiveTextWithoutDamagingReferenceCodes() {
        String sanitized = AiContentPolicy.redactPromptText(
                "CCCD: 012345678901; email sv@example.edu.vn; password=private; xem [K123456789012]");
        assertThat(sanitized)
                .doesNotContain("012345678901", "sv@example.edu.vn", "private")
                .contains("[K123456789012]");
        assertThat(AiContentPolicy.containsSensitiveDocumentContent("CCCD: 012345678901"))
                .isTrue();
        assertThat(AiContentPolicy.containsSensitiveDocumentContent("Điều 12. Hồ sơ cần căn cước công dân."))
                .isFalse();
    }

    @Test
    void normalizesUnicodeAndWhitespace() {
        assertThat(AiContentPolicy.normalizeQuestion("  Học\t phí \n thế nào?  "))
                .isEqualTo("Học phí thế nào?");
    }

    @Test
    void expandsBothAverageTermsWithoutDroppingTheRequestedRegulation() {
        assertThat(AiContentPolicy.normalizeKnowledgeSearchQuery(
                        "Khoản 7 và 8 Điều 14 Quyết định 1194: điểm F trong điểm trung bình học kỳ và tích lũy"))
                .isEqualTo(
                        "Khoản 7 và 8 Điều 14 Quyết định 1194: điểm F trong điểm trung bình học kỳ và điểm trung bình tích lũy");
        assertThat(AiContentPolicy.normalizeKnowledgeSearchQuery("GPA học kì hoặc GPA tích lũy?"))
                .isEqualTo("điểm trung bình học kỳ hoặc điểm trung bình tích lũy?");
        assertThat(AiContentPolicy.normalizeKnowledgeSearchQuery("GPA kỳ và tích lũy của sv@example.edu.vn"))
                .isEqualTo("điểm trung bình học kỳ và điểm trung bình tích lũy của [đã ẩn email]");
    }

    @Test
    void academicCommentRejectsNumbersMarkupAndExcessiveLengthWithoutChangingVerifiedFacts() {
        for (String comment : List.of("GPA là 4.00", "GPA là ٤", "<b>Cố gắng</b>", "```Nội dung```", "a".repeat(1201)))
            assertThat(AiContentPolicy.normalizeAcademicComment(comment, 1200)).isNull();
        assertThat(AiContentPolicy.normalizeAcademicComment(null, 1200)).isNull();
        assertThat(AiContentPolicy.normalizeAcademicComment("  Ưu tiên\n môn chưa đạt. ", 1200))
                .isEqualTo("Ưu tiên môn chưa đạt.");
    }
}
