package com.eduhub.edu_hub.shared.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

class OutboxEventListenerTest {
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-05T10:00:00Z");

    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);
    private final JsonMapper objectMapper = JsonMapper.builder().build();
    private final OutboxEventListener listener = new OutboxEventListener(repository, objectMapper, "test-eduhub");

    @Test
    void savesCompleteEnvelopeAndPreservesExplicitNullInPayload() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("userId", 42L);
        payload.put("nextRetryAt", null);
        var event = new TelemetryEvent("test.event", 2, OCCURRED_AT, "trace-42", payload);
        payload.clear();

        listener.enqueue(event);

        var savedEvent = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(repository).save(savedEvent.capture());
        OutboxEvent queuedEvent = savedEvent.getValue();
        assertThat(queuedEvent.getEventId()).isEqualTo(event.eventId());
        assertThat(queuedEvent.getEventType()).isEqualTo("test.event");
        assertThat(queuedEvent.getSchemaVersion()).isEqualTo(2);
        assertThat(queuedEvent.getOccurredAt()).isEqualTo(OCCURRED_AT);
        assertThat(queuedEvent.getSource()).isEqualTo("test-eduhub");
        assertThat(queuedEvent.getTraceId()).isEqualTo("trace-42");
        assertThat(queuedEvent.getStatus()).isEqualTo(OutboxStatus.PENDING);
        var savedPayload = objectMapper.readTree(queuedEvent.getPayloadJson());
        assertThat(savedPayload.path("userId").asLong()).isEqualTo(42);
        assertThat(savedPayload.path("nextRetryAt").isNull()).isTrue();
    }

    @Test
    void rejectsPayloadThatExceedsByteLimitWithMultibyteCharacters() {
        var event = new TelemetryEvent("test.event", 1, OCCURRED_AT, null, Map.of("message", "ệ".repeat(350_000)));

        assertThatThrownBy(() -> listener.enqueue(event)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void refusesToEnqueueInAReadOnlyTransaction() {
        var event = new TelemetryEvent("test.event", 1, OCCURRED_AT, null, Map.of());

        TransactionSynchronizationManager.setCurrentTransactionReadOnly(true);
        try {
            assertThatThrownBy(() -> listener.enqueue(event)).isInstanceOf(IllegalStateException.class);
            verifyNoInteractions(repository);
        } finally {
            TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
        }
    }
}
