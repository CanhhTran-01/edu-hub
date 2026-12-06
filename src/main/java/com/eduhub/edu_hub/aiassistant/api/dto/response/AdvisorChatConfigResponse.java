package com.eduhub.edu_hub.aiassistant.api.dto.response;

import java.util.List;

public record AdvisorChatConfigResponse(String defaultModel, boolean thinkDefault, List<ChatModelResponse> models) {
    public record ChatModelResponse(String name, boolean supportsThinking) {}
}
