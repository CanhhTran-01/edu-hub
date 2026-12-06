package com.eduhub.edu_hub.aiassistant.application.service;

import static com.eduhub.edu_hub.aiassistant.application.service.AdvisorChatExecution.DEADLINE_STOP_REASON;

import com.eduhub.edu_hub.aiassistant.application.service.AdvisorChatExecution.ChatUsageSnapshot;
import com.eduhub.edu_hub.aiassistant.application.service.AdvisorChatExecution.ModelUsage;
import com.eduhub.edu_hub.aiassistant.application.service.AdvisorChatExecution.StartedToolCall;
import com.eduhub.edu_hub.people.application.facade.PeopleFacade;
import com.eduhub.edu_hub.shared.outbox.TelemetryEvent;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AiUsageTelemetryPublisher {
    private static final String CHAT_USAGE_EVENT_TYPE = "ai.usage";
    private static final int CHAT_USAGE_SCHEMA_VERSION = 1;
    private static final String TOOL_CALL_EVENT_TYPE = "ai.tool_call";
    private static final int TOOL_CALL_SCHEMA_VERSION = 1;
    private static final double NANOS_PER_SECOND = 1_000_000_000.0;
    private static final String ERROR_STATUS = "ERROR";
    private static final String TIMEOUT_STATUS = "TIMEOUT";

    private final ApplicationEventPublisher eventPublisher;
    private final PeopleFacade.Academic peopleAcademicFacade;

    /** Ghi tổng số liệu và từng lần bắt đầu tool bằng một transaction riêng khi worker kết thúc. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void publishChatUsage(ChatUsageSnapshot chatUsage) {
        Map<String, Object> payload = buildChatUsagePayload(chatUsage);

        // UUID lượt dùng để đối soát. Mỗi lần gọi tool có eventId riêng kể cả khi cùng tên.
        String traceId = chatUsage.requestId().toString();
        eventPublisher.publishEvent(new TelemetryEvent(
                chatUsage.requestId(),
                CHAT_USAGE_EVENT_TYPE,
                CHAT_USAGE_SCHEMA_VERSION,
                chatUsage.finishedAt(),
                traceId,
                payload));
        publishToolCallEvents(chatUsage.startedToolCalls(), traceId);
    }

    private Map<String, Object> buildChatUsagePayload(ChatUsageSnapshot chatUsage) {
        ModelUsageSummary usageSummary = summarizeModelUsage(chatUsage);
        String status = toUsageStatus(chatUsage);

        Map<String, Object> payload = new LinkedHashMap<>();
        // userId của handler Telemetry là MSSV. User ID xác thực chỉ dùng để tra hồ sơ qua People.
        peopleAcademicFacade
                .findStudentCodeByUserId(chatUsage.userId())
                .ifPresent(studentCode -> payload.put("userId", studentCode));
        payload.put("feature", "chat");
        payload.put("model", chatUsage.model());
        payload.put("status", status);
        payload.put("promptTokens", usageSummary.promptTokens());
        payload.put("completionTokens", usageSummary.completionTokens());
        payload.put("totalDurationMs", usageSummary.totalDurationMillis());
        payload.put("evalDurationMs", usageSummary.evalDurationMillis());
        payload.put("tokensPerSecond", usageSummary.tokensPerSecond());
        payload.put("errorMessage", toUsageErrorMessage(status, chatUsage.stopReason()));
        payload.put("extra", buildChatUsageExtra(chatUsage, usageSummary.usageIncomplete()));
        payload.values().removeIf(Objects::isNull);
        return payload;
    }

    private ModelUsageSummary summarizeModelUsage(ChatUsageSnapshot chatUsage) {
        List<ModelUsage> modelUsages = chatUsage.reportedModelUsages();
        Long completionTokens = sumTokenCounts(modelUsages, ModelUsage::completionTokens);
        Duration totalDuration = sumDurations(modelUsages, ModelUsage::totalDuration);
        Duration evalDuration = sumDurations(modelUsages, ModelUsage::evalDuration);

        // Chỉ tính tốc độ khi mọi lần gọi model đều báo token đầu ra và thời gian sinh token.
        boolean hasCompleteGenerationMetrics = modelUsages.size() == chatUsage.modelCalls()
                && modelUsages.stream()
                        .allMatch(usage -> usage.completionTokens() != null && usage.evalDuration() != null);
        boolean usageIncomplete = !hasCompleteGenerationMetrics
                || modelUsages.stream()
                        .anyMatch(usage -> usage.promptTokens() == null || usage.totalDuration() == null);
        Double tokensPerSecond = null;
        if (hasCompleteGenerationMetrics && evalDuration != null && evalDuration.isPositive()) {
            double evalSeconds = evalDuration.getSeconds() + evalDuration.getNano() / NANOS_PER_SECOND;
            tokensPerSecond = completionTokens / evalSeconds;
        }
        return new ModelUsageSummary(
                sumTokenCounts(modelUsages, ModelUsage::promptTokens),
                completionTokens,
                totalDuration == null ? null : totalDuration.toMillis(),
                evalDuration == null ? null : evalDuration.toMillis(),
                tokensPerSecond,
                usageIncomplete);
    }

    private Map<String, Object> buildChatUsageExtra(ChatUsageSnapshot chatUsage, boolean usageIncomplete) {
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("modelCalls", chatUsage.modelCalls());
        extra.put("toolCalls", chatUsage.toolCalls());
        extra.put("thinking", chatUsage.thinkingEnabled());
        extra.put("stopReason", chatUsage.stopReason());
        extra.put("usageIncomplete", usageIncomplete);
        if (chatUsage.errorCode() != null) extra.put("errorCode", chatUsage.errorCode());
        return extra;
    }

    private void publishToolCallEvents(List<StartedToolCall> startedToolCalls, String traceId) {
        for (var toolCall : startedToolCalls) {
            eventPublisher.publishEvent(new TelemetryEvent(
                    toolCall.eventId(),
                    TOOL_CALL_EVENT_TYPE,
                    TOOL_CALL_SCHEMA_VERSION,
                    toolCall.occurredAt(),
                    traceId,
                    Map.of("toolName", toolCall.toolName())));
        }
    }

    private String toUsageStatus(ChatUsageSnapshot chatUsage) {
        return switch (chatUsage.state()) {
            case COMPLETED -> "SUCCESS";
            case CANCELLED -> "CANCELLED";
            case FAILED -> chatUsage.modelTimedOut() ? TIMEOUT_STATUS : ERROR_STATUS;
            case LIMIT_REACHED -> DEADLINE_STOP_REASON.equals(chatUsage.stopReason()) ? TIMEOUT_STATUS : ERROR_STATUS;
            case RUNNING -> throw new IllegalStateException("Chưa thể phát usage khi lượt Advisor đang chạy");
        };
    }

    private String toUsageErrorMessage(String status, String stopReason) {
        return switch (status) {
            case ERROR_STATUS -> stopReason;
            case TIMEOUT_STATUS -> DEADLINE_STOP_REASON.equals(stopReason) ? DEADLINE_STOP_REASON : "MODEL_TIMEOUT";
            default -> null;
        };
    }

    private Long sumTokenCounts(List<ModelUsage> usages, Function<ModelUsage, Integer> tokenCount) {
        return usages.stream()
                .map(tokenCount)
                .filter(Objects::nonNull)
                .map(Integer::longValue)
                .reduce(Long::sum)
                .orElse(null);
    }

    private Duration sumDurations(List<ModelUsage> usages, Function<ModelUsage, Duration> duration) {
        return usages.stream()
                .map(duration)
                .filter(Objects::nonNull)
                .reduce(Duration::plus)
                .orElse(null);
    }

    private record ModelUsageSummary(
            Long promptTokens,
            Long completionTokens,
            Long totalDurationMillis,
            Long evalDurationMillis,
            Double tokensPerSecond,
            boolean usageIncomplete) {}
}
