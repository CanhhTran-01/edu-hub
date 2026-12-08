package com.eduhub.aiassistant.api.dto.response;

import java.time.LocalDateTime;
import java.util.List;

public record ChatSessionDetailResponse(
        String sessionId,
        String title,
        String topicType,
        boolean pinned,
        LocalDateTime startedAt,
        List<ChatHistoryMessageResponse> messages) {}
