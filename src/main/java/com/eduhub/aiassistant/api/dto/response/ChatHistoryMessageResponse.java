package com.eduhub.aiassistant.api.dto.response;

import com.eduhub.aiassistant.domain.enums.ChatMessageRole;
import java.time.LocalDateTime;
import java.util.List;

public record ChatHistoryMessageResponse(
        String messageId,
        ChatMessageRole role,
        String content,
        LocalDateTime sentAt,
        List<CitationResponse> citations,
        AdvisorMessagePayloadResponse payload) {}
