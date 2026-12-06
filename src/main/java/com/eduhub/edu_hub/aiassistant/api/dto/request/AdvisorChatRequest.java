package com.eduhub.edu_hub.aiassistant.api.dto.request;

import com.eduhub.edu_hub.aiassistant.application.exception.AiAssistantException;
import com.eduhub.edu_hub.shared.exception.ErrorCode;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonSetter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.Data;
import tools.jackson.databind.JsonNode;

/** Định danh chủ sở hữu luôn từ principal */
@Data
public class AdvisorChatRequest {
    @Size(max = 20)
    private String sessionId;

    @NotNull
    private UUID clientRequestId;

    @NotBlank
    @Size(max = 2000)
    private String message;

    private String model;
    private Boolean think;

    @JsonSetter("model")
    public void readModel(JsonNode requestedModel) {
        if (requestedModel == null || requestedModel.isNull()) {
            model = null;
        } else if (requestedModel.isString()) {
            model = requestedModel.asString();
        } else {
            throw new AiAssistantException(ErrorCode.VALIDATION_ERROR, "model", "Model phải là chuỗi");
        }
    }

    @JsonSetter("think")
    public void readThink(JsonNode requestedThink) {
        if (requestedThink == null || requestedThink.isNull()) {
            think = null;
        } else if (requestedThink.isBoolean()) {
            think = requestedThink.asBoolean();
        } else {
            throw new AiAssistantException(ErrorCode.VALIDATION_ERROR, "think", "Chế độ suy nghĩ phải là boolean");
        }
    }

    @JsonAnySetter
    public void rejectUnknownField(String field, Object fieldValue) {
        throw new AiAssistantException(ErrorCode.VALIDATION_ERROR, field, "Trường chưa được hỗ trợ: " + field);
    }
}
