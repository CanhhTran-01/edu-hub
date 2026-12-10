package com.eduhub.advisor.application.service;

import static com.eduhub.advisor.application.service.AdvisorChatExecution.DEADLINE_STOP_REASON;

import com.eduhub.advisor.application.service.AdvisorChatExecution.ChatUsageSnapshot;
import com.eduhub.advisor.application.service.AdvisorChatExecution.IntentClassificationUsage;
import com.eduhub.advisor.application.service.AdvisorChatExecution.ModelUsage;
import com.eduhub.advisor.application.service.AdvisorChatExecution.StartedToolCall;
import com.eduhub.advisor.domain.enums.AdvisorRequestState;
import com.eduhub.people.application.facade.PeopleFacade;
import com.eduhub.shared.outbox.TelemetryEvent;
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
    private static final String MODEL_USAGE_EVENT_TYPE = "ai.usage";
    private static final int MODEL_USAGE_SCHEMA_VERSION = 1;
    private static final String TOOL_CALL_EVENT_TYPE = "ai.tool_call";
    private static final int TOOL_CALL_SCHEMA_VERSION = 1;
    private static final double NANOS_PER_SECOND = 1_000_000_000.0;
    private static final String ERROR_STATUS = "ERROR";
    private static final String TIMEOUT_STATUS = "TIMEOUT";

    private final ApplicationEventPublisher eventPublisher;
    private final PeopleFacade.Academic peopleAcademicFacade;

    /** Ghi số liệu theo tính năng và từng lần bắt đầu tool trong transaction riêng khi worker kết thúc. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void publishChatUsage(ChatUsageSnapshot chatUsage) {
        // userId của handler Telemetry là MSSV. User ID xác thực chỉ dùng để tra hồ sơ qua People.
        String studentCode =
                peopleAcademicFacade.findStudentCodeByUserId(chatUsage.userId()).orElse(null);

        // UUID lượt dùng để đối soát. Mỗi lần gọi tool có eventId riêng kể cả khi cùng tên.
        String traceId = chatUsage.requestId().toString();
        if (chatUsage.intentClassificationUsage() != null)
            publishIntentClassificationUsage(chatUsage.intentClassificationUsage(), studentCode, traceId);
        if (chatUsage.chatModelCalls() > 0) {
            eventPublisher.publishEvent(new TelemetryEvent(
                    chatUsage.requestId(),
                    MODEL_USAGE_EVENT_TYPE,
                    MODEL_USAGE_SCHEMA_VERSION,
                    chatUsage.finishedAt(),
                    traceId,
                    buildChatUsagePayload(chatUsage, studentCode)));
        }
        publishToolCallEvents(chatUsage.startedToolCalls(), traceId);
    }

    private void publishIntentClassificationUsage(
            IntentClassificationUsage classification, String studentCode, String traceId) {
        List<ModelUsage> reportedUsages =
                classification.reportedUsage() == null ? List.of() : List.of(classification.reportedUsage());
        var usageSummary = summarizeModelUsage(reportedUsages, 1);
        String status =
                toUsageStatus(classification.state(), classification.modelTimedOut(), classification.stopReason());
        var extra = Map.<String, Object>of(
                "modelCalls",
                1,
                "toolCalls",
                0,
                "thinking",
                false,
                "stopReason",
                classification.stopReason(),
                "usageIncomplete",
                usageSummary.usageIncomplete(),
                "elapsedMs",
                classification.elapsedMillis());
        eventPublisher.publishEvent(new TelemetryEvent(
                classification.eventId(),
                MODEL_USAGE_EVENT_TYPE,
                MODEL_USAGE_SCHEMA_VERSION,
                classification.finishedAt(),
                traceId,
                buildUsagePayload(
                        studentCode,
                        "intent_classification",
                        classification.model(),
                        status,
                        classification.stopReason(),
                        usageSummary,
                        extra)));
    }

    private Map<String, Object> buildChatUsagePayload(ChatUsageSnapshot chatUsage, String studentCode) {
        var usageSummary = summarizeModelUsage(chatUsage.reportedChatModelUsages(), chatUsage.chatModelCalls());
        String status = toUsageStatus(chatUsage.state(), chatUsage.chatModelTimedOut(), chatUsage.stopReason());
        return buildUsagePayload(
                studentCode,
                "chat",
                chatUsage.model(),
                status,
                chatUsage.stopReason(),
                usageSummary,
                buildChatUsageExtra(chatUsage, usageSummary.usageIncomplete()));
    }

    private Map<String, Object> buildUsagePayload(
            String studentCode,
            String feature,
            String model,
            String status,
            String stopReason,
            ModelUsageSummary usageSummary,
            Map<String, Object> extra) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("userId", studentCode);
        payload.put("feature", feature);
        payload.put("model", model);
        payload.put("status", status);
        payload.put("promptTokens", usageSummary.promptTokens());
        payload.put("completionTokens", usageSummary.completionTokens());
        payload.put("totalDurationMs", usageSummary.totalDurationMillis());
        payload.put("evalDurationMs", usageSummary.evalDurationMillis());
        payload.put("tokensPerSecond", usageSummary.tokensPerSecond());
        payload.put("errorMessage", toUsageErrorMessage(status, stopReason));
        payload.put("extra", extra);
        payload.values().removeIf(Objects::isNull);
        return payload;
    }

    private ModelUsageSummary summarizeModelUsage(List<ModelUsage> modelUsages, int modelCalls) {
        Long completionTokens = sumTokenCounts(modelUsages, ModelUsage::completionTokens);
        Duration totalDuration = sumDurations(modelUsages, ModelUsage::totalDuration);
        Duration evalDuration = sumDurations(modelUsages, ModelUsage::evalDuration);

        // Chỉ tính tốc độ khi mọi lần gọi model đều báo token đầu ra và thời gian sinh token.
        boolean hasCompleteGenerationMetrics = modelUsages.size() == modelCalls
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
        extra.put("modelCalls", chatUsage.chatModelCalls());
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

    private String toUsageStatus(AdvisorRequestState state, boolean modelTimedOut, String stopReason) {
        return switch (state) {
            case COMPLETED -> "SUCCESS";
            case CANCELLED -> "CANCELLED";
            case FAILED -> modelTimedOut ? TIMEOUT_STATUS : ERROR_STATUS;
            case LIMIT_REACHED -> DEADLINE_STOP_REASON.equals(stopReason) ? TIMEOUT_STATUS : ERROR_STATUS;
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
