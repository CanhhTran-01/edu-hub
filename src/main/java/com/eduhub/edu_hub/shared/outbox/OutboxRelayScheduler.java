package com.eduhub.edu_hub.shared.outbox;

import com.eduhub.edu_hub.shared.outbox.OutboxRelayConfiguration.RelaySettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

@Slf4j
public class OutboxRelayScheduler {
    private static final String TELEMETRY_EVENT_PATH = "/api/telemetry/events";
    private static final Duration CLAIM_GRACE_PERIOD = Duration.ofSeconds(30);

    private final OutboxEventRepository repository;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final RelaySettings settings;
    private final RestClient telemetryClient;
    private final Duration claimDuration;

    public OutboxRelayScheduler(
            OutboxEventRepository repository,
            PlatformTransactionManager transactionManager,
            Clock clock,
            RelaySettings settings,
            RestClient telemetryClient) {
        this.repository = repository;
        this.clock = clock;
        this.settings = settings;
        this.telemetryClient = telemetryClient;
        this.claimDuration =
                settings.connectTimeout().plus(settings.readTimeout()).plus(CLAIM_GRACE_PERIOD);
        this.transaction = new TransactionTemplate(transactionManager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Scheduled(fixedDelayString = "${telemetry.outbox.fixed-delay}", scheduler = "outboxRelayTaskScheduler")
    public void relayPendingEvents() {
        List<Long> dueEventIds = repository.findDueEventIds(clock.instant(), settings.batchSize());
        for (long outboxId : dueEventIds) {
            try {
                relayEvent(outboxId);
            } catch (RuntimeException exception) {
                // Lỗi lưu kết quả để lại lease cho lượt sau tiếp quản. Telemetry khử trùng theo eventId.
                log.warn(
                        "Relay outbox bị gián đoạn: outboxId={}, errorType={}",
                        outboxId,
                        exception.getClass().getSimpleName());
            }
        }
    }

    private void relayEvent(long outboxId) {
        // Nhận ngay trước khi gửi để các bản ghi cuối lô không hết lease trong lúc chờ đến lượt.
        ClaimedEvent claimedEvent = transaction.execute(status -> claimEvent(outboxId));
        if (claimedEvent == null) return;

        // Gọi HTTP sau khi transaction nhận việc đã kết thúc.
        String deliveryError = sendToTelemetry(claimedEvent.request());
        OutboxStatus savedStatus = transaction.execute(status -> recordDeliveryOutcome(claimedEvent, deliveryError));
        if (savedStatus == OutboxStatus.SENT) {
            log.info(
                    "Telemetry đã xác nhận sự kiện: eventId={}",
                    claimedEvent.request().eventId());
        } else if (savedStatus == OutboxStatus.FAILED) {
            log.warn(
                    "Outbox đã hết lượt gửi: eventId={}, errorCode={}",
                    claimedEvent.request().eventId(),
                    deliveryError);
        } else if (savedStatus == OutboxStatus.PENDING) {
            log.info(
                    "Outbox đang chờ gửi lại: eventId={}, errorCode={}",
                    claimedEvent.request().eventId(),
                    deliveryError);
        }
    }

    private ClaimedEvent claimEvent(long outboxId) {
        Instant now = clock.instant();
        OutboxEvent event = repository.findDueEventForUpdate(outboxId, now).orElse(null);
        if (event == null) return null;
        // Áp dụng giới hạn mới cả khi cấu hình giảm số lần gửi của các bản ghi đang chờ.
        if (event.getRetryCount() >= settings.maxAttempts()) {
            event.markAttemptsExhausted();
            return null;
        }
        UUID claimToken = UUID.randomUUID();
        event.claim(claimToken, now.plus(claimDuration));
        return new ClaimedEvent(
                outboxId,
                claimToken,
                new TelemetryEnvelopeRequest(
                        event.getEventId(),
                        event.getEventType(),
                        event.getSource(),
                        event.getOccurredAt().toString(),
                        event.getSchemaVersion(),
                        event.getTraceId(),
                        event.getPayloadJson()));
    }

    private String sendToTelemetry(TelemetryEnvelopeRequest request) {
        try {
            var response = telemetryClient
                    .post()
                    .uri(TELEMETRY_EVENT_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .toEntity(JsonNode.class);
            if (!response.getStatusCode().is2xxSuccessful())
                return "HTTP_" + response.getStatusCode().value();
            JsonNode body = response.getBody();
            return body != null && "SUCCESS".equals(body.path("code").asString("")) ? null : "INVALID_ACKNOWLEDGEMENT";
        } catch (RestClientResponseException exception) {
            return "HTTP_" + exception.getStatusCode().value();
        } catch (ResourceAccessException exception) {
            return "TELEMETRY_UNREACHABLE";
        } catch (RestClientException exception) {
            return "INVALID_RESPONSE";
        }
    }

    private OutboxStatus recordDeliveryOutcome(ClaimedEvent claimedEvent, String deliveryError) {
        // Chỉ chủ sở hữu lease hiện tại được ghi kết quả. Phản hồi đến muộn không ghi đè lượt tiếp quản.
        OutboxEvent event = repository
                .findClaimedEventForUpdate(claimedEvent.outboxId(), claimedEvent.claimToken())
                .orElse(null);
        if (event == null) return null;

        Instant now = clock.instant();
        if (deliveryError == null) {
            event.markSent(now);
        } else {
            int failedAttempts = event.getRetryCount() + 1;
            List<Duration> retryDelays = settings.retryDelays();
            Duration retryDelay = retryDelays.get(Math.min(failedAttempts - 1, retryDelays.size() - 1));
            Instant nextRetryAt = failedAttempts < settings.maxAttempts() ? now.plus(retryDelay) : null;
            event.recordFailedAttempt(deliveryError, nextRetryAt);
        }
        return event.getStatus();
    }

    private record ClaimedEvent(long outboxId, UUID claimToken, TelemetryEnvelopeRequest request) {}

    // Dữ liệu gửi HTTP giữ nguyên chuỗi JSON payload đã lưu qua mọi lần thử.
    private record TelemetryEnvelopeRequest(
            UUID eventId,
            String eventType,
            String source,
            String occurredAt,
            int schemaVersion,
            String traceId,
            String payload) {}
}
