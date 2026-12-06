package com.eduhub.edu_hub.shared.outbox;

import java.nio.charset.StandardCharsets;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

@Component
@Slf4j
public class OutboxEventListener {
    private static final int MAX_PAYLOAD_BYTES = 1024 * 1024;

    private final OutboxEventRepository repository;
    private final ObjectMapper objectMapper;
    private final String source;

    public OutboxEventListener(
            OutboxEventRepository repository,
            ObjectMapper objectMapper,
            @Value("${telemetry.outbox.source:eduhub-system}") String source) {
        if (source.isBlank() || source.length() > 100) {
            throw new IllegalArgumentException("TELEMETRY_SOURCE phải có từ 1 đến 100 ký tự");
        }
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.source = source;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(TelemetryEvent event) {
        // Lưu đồng bộ trong transaction của bên phát để rollback nghiệp vụ hủy cả bản ghi outbox.
        if (TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("TelemetryEvent cần được phát trong transaction ghi");
        }
        byte[] payloadBytes = objectMapper.writeValueAsBytes(event.payload());
        if (payloadBytes.length > MAX_PAYLOAD_BYTES) {
            throw new IllegalArgumentException("Payload Telemetry vượt quá 1 MiB");
        }
        repository.save(new OutboxEvent(event, source, new String(payloadBytes, StandardCharsets.UTF_8)));
        log.debug("Đã đưa sự kiện vào outbox trong transaction: eventId={}", event.eventId());
    }
}
