package com.eduhub.edu_hub.shared.outbox;

import com.eduhub.edu_hub.shared.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "outbox_event")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OutboxEvent extends BaseEntity {
    @Column(name = "event_id", nullable = false, updatable = false)
    private UUID eventId;

    @Column(name = "event_type", nullable = false, updatable = false, length = 200)
    private String eventType;

    @Column(nullable = false, updatable = false, length = 100)
    private String source;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Column(name = "schema_version", nullable = false, updatable = false)
    private int schemaVersion;

    @Column(name = "trace_id", updatable = false, length = 100)
    private String traceId;

    @Column(name = "payload", nullable = false, updatable = false, columnDefinition = "text")
    private String payloadJson;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private OutboxStatus status = OutboxStatus.PENDING;

    @Column(name = "retry_count", nullable = false)
    private int retryCount;

    @Column(name = "next_retry_at")
    private Instant nextRetryAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "last_error", columnDefinition = "text")
    private String lastError;

    @Column(name = "claim_token")
    private UUID claimToken;

    @Column(name = "claim_until")
    private Instant claimUntil;

    OutboxEvent(TelemetryEvent event, String source, String payloadJson) {
        this.eventId = event.eventId();
        this.eventType = event.eventType();
        this.source = source;
        this.occurredAt = event.occurredAt();
        this.schemaVersion = event.schemaVersion();
        this.traceId = event.traceId();
        this.payloadJson = payloadJson;
    }

    void claim(UUID claimToken, Instant claimUntil) {
        this.claimToken = claimToken;
        this.claimUntil = claimUntil;
    }

    void markSent(Instant sentAt) {
        status = OutboxStatus.SENT;
        this.sentAt = sentAt;
        lastError = null;
        nextRetryAt = null;
        releaseClaim();
    }

    void recordFailedAttempt(String errorCode, Instant nextRetryAt) {
        retryCount++;
        lastError = errorCode;
        this.nextRetryAt = nextRetryAt;
        if (nextRetryAt == null) status = OutboxStatus.FAILED;
        releaseClaim();
    }

    void markAttemptsExhausted() {
        status = OutboxStatus.FAILED;
        nextRetryAt = null;
        releaseClaim();
    }

    private void releaseClaim() {
        claimToken = null;
        claimUntil = null;
    }
}
