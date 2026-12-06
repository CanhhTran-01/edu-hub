package com.eduhub.edu_hub.shared.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.eduhub.edu_hub.shared.outbox.OutboxRelayConfiguration.RelaySettings;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

class OutboxRelaySchedulerTest {
    private static final Instant SENT_AT = Instant.parse("2026-12-05T10:01:00Z");
    private static final Instant OCCURRED_AT = SENT_AT.minusSeconds(60);
    private static final String TELEMETRY_BASE_URL = "https://telemetry.example.test";
    private static final String TEST_API_KEY = "outbox-unit-test";

    private final Clock clock = mock(Clock.class);
    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);
    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    private final AtomicBoolean transactionOpen = new AtomicBoolean();
    private MockRestServiceServer telemetryServer;
    private OutboxRelayScheduler scheduler;

    @BeforeEach
    void setUp() {
        when(clock.instant()).thenReturn(SENT_AT);
        when(transactionManager.getTransaction(any())).thenAnswer(invocation -> {
            assertThat(transactionOpen.getAndSet(true)).isFalse();
            return new SimpleTransactionStatus();
        });
        doAnswer(invocation -> {
                    transactionOpen.set(false);
                    return null;
                })
                .when(transactionManager)
                .commit(any());

        var settings = new RelaySettings(
                URI.create(TELEMETRY_BASE_URL),
                Duration.ofSeconds(5),
                Duration.ofSeconds(10),
                50,
                5,
                List.of(Duration.ofSeconds(5), Duration.ofSeconds(30), Duration.ofMinutes(2), Duration.ofMinutes(10)));
        var clientBuilder = OutboxRelayConfiguration.outboxTelemetryClient(settings, TEST_API_KEY)
                .mutate();
        telemetryServer = MockRestServiceServer.bindTo(clientBuilder).build();
        scheduler = new OutboxRelayScheduler(repository, transactionManager, clock, settings, clientBuilder.build());
    }

    @Test
    void sendsStoredEnvelopeAsJsonStringOutsideTransactionAndRecordsAcknowledgement() {
        var event = queuedEvent(1L);
        when(repository.findDueEventIds(SENT_AT, 50)).thenReturn(List.of(event.getId()));
        stubClaimAndOutcome(event);
        expectDelivery(
                event,
                withSuccess(
                        """
                {"success":true,"code":"SUCCESS"}
                """,
                        MediaType.APPLICATION_JSON));

        scheduler.relayPendingEvents();

        telemetryServer.verify();
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.SENT);
        assertThat(event.getSentAt()).isEqualTo(SENT_AT);
        assertThat(event.getLastError()).isNull();
        assertThat(event.getClaimToken()).isNull();
        assertThat(event.getClaimUntil()).isNull();
    }

    @ParameterizedTest
    @MethodSource("failedDeliveries")
    void recordsRetryWithSafeErrorWhenTelemetryDoesNotAcknowledge(ResponseCreator response, String errorCode) {
        var event = queuedEvent(1L);
        when(repository.findDueEventIds(SENT_AT, 50)).thenReturn(List.of(event.getId()));
        stubClaimAndOutcome(event);
        expectDelivery(event, response);

        scheduler.relayPendingEvents();

        telemetryServer.verify();
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(event.getRetryCount()).isEqualTo(1);
        assertThat(event.getNextRetryAt()).isEqualTo(SENT_AT.plusSeconds(5));
        assertThat(event.getLastError()).isEqualTo(errorCode);
        assertThat(event.getClaimUntil()).isNull();
    }

    static Stream<Arguments> failedDeliveries() {
        return Stream.of(
                Arguments.of(withStatus(HttpStatus.UNAUTHORIZED), "HTTP_401"),
                Arguments.of(withStatus(HttpStatus.INTERNAL_SERVER_ERROR), "HTTP_500"),
                Arguments.of(withStatus(HttpStatus.TEMPORARY_REDIRECT), "HTTP_307"),
                Arguments.of(withSuccess("{", MediaType.APPLICATION_JSON), "INVALID_RESPONSE"),
                Arguments.of(withSuccess("{\"code\":\"E001\"}", MediaType.APPLICATION_JSON), "INVALID_ACKNOWLEDGEMENT"),
                Arguments.of(withException(new SocketTimeoutException("Hết thời gian chờ")), "TELEMETRY_UNREACHABLE"));
    }

    @Test
    void retriesSameEventIdAndProcessesOtherEventsInTheBatch() {
        var firstEvent = queuedEvent(1L);
        var secondEvent = queuedEvent(2L);
        Instant nextAttempt = SENT_AT.plusSeconds(5);
        when(repository.findDueEventIds(SENT_AT, 50)).thenReturn(List.of(1L, 2L));
        when(repository.findDueEventIds(nextAttempt, 50)).thenReturn(List.of(1L));
        stubClaimAndOutcome(firstEvent);
        stubClaimAndOutcome(secondEvent);
        expectDelivery(firstEvent, withStatus(HttpStatus.BAD_REQUEST));
        expectDelivery(secondEvent, withSuccess("{\"code\":\"SUCCESS\"}", MediaType.APPLICATION_JSON));
        expectDelivery(firstEvent, withSuccess("{\"code\":\"SUCCESS\"}", MediaType.APPLICATION_JSON));

        scheduler.relayPendingEvents();
        assertThat(firstEvent.getNextRetryAt()).isEqualTo(nextAttempt);
        assertThat(secondEvent.getStatus()).isEqualTo(OutboxStatus.SENT);
        when(clock.instant()).thenReturn(nextAttempt);
        scheduler.relayPendingEvents();

        telemetryServer.verify();
        assertThat(firstEvent.getStatus()).isEqualTo(OutboxStatus.SENT);
        assertThat(firstEvent.getRetryCount()).isEqualTo(1);
        assertThat(firstEvent.getNextRetryAt()).isNull();
        assertThat(firstEvent.getLastError()).isNull();
    }

    @Test
    void marksEventFailedAfterItsLastAttempt() {
        var event = queuedEvent(1L);
        for (int attempt = 1; attempt <= 4; attempt++) {
            event.recordFailedAttempt("HTTP_500", SENT_AT);
        }
        when(repository.findDueEventIds(SENT_AT, 50)).thenReturn(List.of(event.getId()));
        stubClaimAndOutcome(event);
        expectDelivery(event, withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        scheduler.relayPendingEvents();

        telemetryServer.verify();
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(event.getRetryCount()).isEqualTo(5);
        assertThat(event.getNextRetryAt()).isNull();
        assertThat(event.getLastError()).isEqualTo("HTTP_500");
    }

    @Test
    void skipsEventClaimedBetweenBatchReadAndRowLock() {
        when(repository.findDueEventIds(SENT_AT, 50)).thenReturn(List.of(1L));
        when(repository.findDueEventForUpdate(1L, SENT_AT)).thenReturn(Optional.empty());

        scheduler.relayPendingEvents();

        telemetryServer.verify();
    }

    @Test
    void leavesNewClaimIntactWhenThePreviousResponseArrivesLate() {
        var event = queuedEvent(1L);
        var newClaimToken = UUID.randomUUID();
        when(repository.findDueEventIds(SENT_AT, 50)).thenReturn(List.of(event.getId()));
        stubClaimAndOutcome(event);
        expectDelivery(event, request -> {
            event.claim(newClaimToken, SENT_AT.plusSeconds(90));
            return withSuccess("{\"code\":\"SUCCESS\"}", MediaType.APPLICATION_JSON)
                    .createResponse(request);
        });

        scheduler.relayPendingEvents();

        telemetryServer.verify();
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(event.getClaimToken()).isEqualTo(newClaimToken);
        assertThat(event.getSentAt()).isNull();
    }

    @Test
    void leavesTransactionsUntouchedWhenBatchIsEmpty() {
        when(repository.findDueEventIds(SENT_AT, 50)).thenReturn(List.of());

        scheduler.relayPendingEvents();

        telemetryServer.verify();
        verifyNoInteractions(transactionManager);
    }

    private void stubClaimAndOutcome(OutboxEvent event) {
        when(repository.findDueEventForUpdate(eq(event.getId()), any())).thenReturn(Optional.of(event));
        when(repository.findClaimedEventForUpdate(eq(event.getId()), any())).thenAnswer(invocation -> {
            UUID claimToken = invocation.getArgument(1);
            assertThat(transactionOpen).isTrue();
            return claimToken.equals(event.getClaimToken()) ? Optional.of(event) : Optional.empty();
        });
    }

    private void expectDelivery(OutboxEvent event, ResponseCreator response) {
        telemetryServer
                .expect(requestTo(TELEMETRY_BASE_URL + "/api/telemetry/events"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-API-Key", TEST_API_KEY))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.eventId").value(event.getEventId().toString()))
                .andExpect(jsonPath("$.eventType").value(event.getEventType()))
                .andExpect(jsonPath("$.source").value(event.getSource()))
                .andExpect(jsonPath("$.occurredAt").value(event.getOccurredAt().toString()))
                .andExpect(jsonPath("$.schemaVersion").value(event.getSchemaVersion()))
                .andExpect(jsonPath("$.traceId").value(event.getTraceId()))
                .andExpect(jsonPath("$.payload").value(event.getPayloadJson()))
                .andExpect(request -> assertThat(transactionOpen).isFalse())
                .andRespond(response);
    }

    private static OutboxEvent queuedEvent(long outboxId) {
        var event = new TelemetryEvent("test.event", 1, OCCURRED_AT, "trace-1", Map.of("actorUserId", 42));
        var queuedEvent = new OutboxEvent(event, "test-eduhub", "{\"actorUserId\":42}");
        queuedEvent.setId(outboxId);
        return queuedEvent;
    }
}
