package com.eduhub.advisor.application.service;

import com.eduhub.academic.api.dto.response.AdvisorAcademicProfileResponse;
import com.eduhub.advisor.api.dto.response.ChatResponse;
import java.util.Map;
import java.util.function.BiConsumer;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ChatCompletionEvents {
    private static final int COMPONENT_SCHEMA_VERSION = 1;
    private static final int MAXIMUM_DELTA_CODE_POINTS = 256;

    static void emitAnswerEvents(
            ChatResponse savedResponse,
            AdvisorAcademicProfileResponse academicProfile,
            BiConsumer<String, Object> emitEvent) {
        emitAcademicComponent("academic_profile", "academicProfile", academicProfile, emitEvent);
        // Phát đúng payload đã commit, cùng cấu trúc với lịch sử và response trong GET status.
        var savedPayload = savedResponse.getPayload();
        if (savedPayload != null) {
            emitAcademicComponent("gpa_goal", "gpaGoal", savedPayload.gpaGoal(), emitEvent);
            emitAcademicComponent(
                    "prerequisite_impact", "prerequisiteImpact", savedPayload.prerequisiteImpact(), emitEvent);
            emitAcademicComponent("exam_score", "examScore", savedPayload.examScore(), emitEvent);
            emitAcademicComponent("academic_progress", "academicProgress", savedPayload.academicProgress(), emitEvent);
            emitAcademicComponent("graduation_goal", "graduationGoal", savedPayload.graduationGoal(), emitEvent);
        }
        if (!savedResponse.getCitations().isEmpty()) {
            emitEvent.accept(
                    "ui.component",
                    Map.of(
                            "type",
                            "knowledge_sources",
                            "schemaVersion",
                            COMPONENT_SCHEMA_VERSION,
                            "payload",
                            savedResponse.getCitations()));
        }
        emitAnswerText(savedResponse.getContent(), emitEvent);
    }

    private static void emitAcademicComponent(
            String componentType, String contextKey, Object componentPayload, BiConsumer<String, Object> emitEvent) {
        if (componentPayload == null) return;
        emitEvent.accept(
                "ui.component",
                Map.of("type", componentType, "schemaVersion", COMPONENT_SCHEMA_VERSION, "payload", componentPayload));
        emitEvent.accept("context.updated", Map.of(contextKey, componentPayload));
    }

    private static void emitAnswerText(String content, BiConsumer<String, Object> emitEvent) {
        // Buffer câu trả lời để hậu kiểm và kiểm tra lại nguồn trước khi phát, không giả lập tốc độ gõ.
        for (int offset = 0; offset < content.length(); ) {
            int end = content.offsetByCodePoints(
                    offset, Math.min(MAXIMUM_DELTA_CODE_POINTS, content.codePointCount(offset, content.length())));
            emitEvent.accept("text.delta", Map.of("delta", content.substring(offset, end)));
            offset = end;
        }
    }
}
