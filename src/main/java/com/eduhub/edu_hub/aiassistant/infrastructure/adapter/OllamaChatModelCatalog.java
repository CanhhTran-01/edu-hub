package com.eduhub.edu_hub.aiassistant.infrastructure.adapter;

import com.eduhub.edu_hub.aiassistant.api.dto.response.AdvisorChatConfigResponse;
import com.eduhub.edu_hub.aiassistant.api.dto.response.AdvisorChatConfigResponse.ChatModelResponse;
import com.eduhub.edu_hub.aiassistant.application.exception.AiAssistantException;
import com.eduhub.edu_hub.aiassistant.infrastructure.config.AiRagProperties;
import com.eduhub.edu_hub.shared.exception.ErrorCode;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

/** Đọc model đã cài và khả năng của chúng trước khi Agent nhận lượt chat. */
@Component
public class OllamaChatModelCatalog {
    private final RestClient ollamaRestClient;

    public OllamaChatModelCatalog(@Qualifier("ollamaRestClient") RestClient ollamaRestClient) {
        this.ollamaRestClient = ollamaRestClient;
    }

    public AdvisorChatConfigResponse findChatConfig(String configuredDefaultModel, boolean thinkDefault) {
        var models = findInstalledChatModelNames().stream()
                .map(this::inspectChatModel)
                .flatMap(Optional::stream)
                .toList();
        String defaultModel = models.stream()
                .map(ChatModelResponse::name)
                .filter(name -> matchesModelName(name, configuredDefaultModel))
                .findFirst()
                .orElse(configuredDefaultModel);
        return new AdvisorChatConfigResponse(defaultModel, thinkDefault, models);
    }

    public Optional<ChatModelResponse> findChatModel(String requestedName) {
        return findInstalledChatModelNames().stream()
                .filter(name -> matchesModelName(name, requestedName))
                .findFirst()
                .flatMap(this::inspectChatModel);
    }

    private boolean matchesModelName(String installedName, String requestedName) {
        return installedName.equals(requestedName)
                || (requestedName.lastIndexOf(':') <= requestedName.lastIndexOf('/')
                        && installedName.equals(requestedName + ":latest"));
    }

    private List<String> findInstalledChatModelNames() {
        try {
            var response = ollamaRestClient.get().uri("/api/tags").retrieve().body(InstalledModels.class);
            if (response == null) throw new AiAssistantException(ErrorCode.AI_SERVICE_UNAVAILABLE);
            if (response.models() == null) return List.of();
            return response.models().stream()
                    .filter(model -> model != null
                            && !StringUtils.hasText(model.remoteHost())
                            && !StringUtils.hasText(model.remoteModel()))
                    .map(InstalledModel::name)
                    .filter(StringUtils::hasText)
                    .filter(name -> !AiRagProperties.isSupportedEmbeddingModel(name))
                    .distinct()
                    .sorted()
                    .toList();
        } catch (RestClientException exception) {
            throw new AiAssistantException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        }
    }

    private Optional<ChatModelResponse> inspectChatModel(String name) {
        try {
            var model = ollamaRestClient
                    .post()
                    .uri("/api/show")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("model", name))
                    .retrieve()
                    .body(ModelDetails.class);
            if (model == null) throw new AiAssistantException(ErrorCode.AI_SERVICE_UNAVAILABLE);
            if (StringUtils.hasText(model.remoteHost())
                    || StringUtils.hasText(model.remoteModel())
                    || model.capabilities() == null
                    || !model.capabilities().contains("completion")
                    || !model.capabilities().contains("tools")) return Optional.empty();
            return Optional.of(new ChatModelResponse(name, model.supportsThinkingToggle()));
        } catch (HttpClientErrorException.NotFound exception) {
            // Model có thể bị gỡ sau khi Ollama trả danh sách cài đặt.
            return Optional.empty();
        } catch (RestClientException exception) {
            throw new AiAssistantException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record InstalledModels(List<InstalledModel> models) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record InstalledModel(
            String name,
            @JsonProperty("remote_host") String remoteHost,
            @JsonProperty("remote_model") String remoteModel) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ModelDetails(
            List<String> capabilities,
            JsonNode thinking,
            JsonNode details,
            @JsonProperty("remote_host") String remoteHost,
            @JsonProperty("remote_model") String remoteModel) {
        boolean supportsThinkingToggle() {
            // Ollama mới công bố giá trị công tắc. Bản cũ chỉ có capability và họ model.
            if (thinking != null && thinking.path("values").isArray()) {
                boolean canEnable = false;
                boolean canDisable = false;
                for (var option : thinking.path("values")) {
                    if (option.isBoolean()) {
                        canEnable |= option.asBoolean();
                        canDisable |= !option.asBoolean();
                    }
                }
                return canEnable && canDisable;
            }
            return capabilities.contains("thinking")
                    && (details == null
                            || !"gptoss".equals(details.path("family").asString()));
        }
    }
}
