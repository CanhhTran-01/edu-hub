package com.eduhub.edu_hub.shared.outbox;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Sự kiện do module phát trong transaction ghi. Payload chỉ chứa dữ liệu cần gửi sang Telemetry. */
public record TelemetryEvent(
        UUID eventId, String eventType, int schemaVersion, Instant occurredAt, String traceId, Map<String, ?> payload) {

    public TelemetryEvent(
            String eventType, int schemaVersion, Instant occurredAt, String traceId, Map<String, ?> payload) {
        this(UUID.randomUUID(), eventType, schemaVersion, occurredAt, traceId, payload);
    }

    public TelemetryEvent {
        Objects.requireNonNull(eventId, "Thiếu mã định danh sự kiện");
        Objects.requireNonNull(occurredAt, "Thiếu thời điểm xảy ra sự kiện");
        if (eventType == null || eventType.isBlank() || eventType.length() > 200) {
            throw new IllegalArgumentException("Loại sự kiện phải có từ 1 đến 200 ký tự");
        }
        if (schemaVersion < 1) {
            throw new IllegalArgumentException("Phiên bản payload phải từ 1 trở lên");
        }
        if (traceId != null && traceId.length() > 100) {
            throw new IllegalArgumentException("Mã tương quan tối đa 100 ký tự");
        }
        // Cho phép null trong diff để phân biệt giá trị bị xóa với trường vắng mặt.
        payload = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(payload, "Thiếu payload")));
    }
}
