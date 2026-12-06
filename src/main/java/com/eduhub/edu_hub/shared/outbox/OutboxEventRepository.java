package com.eduhub.edu_hub.shared.outbox;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {
    String DUE_EVENTS_CONDITION =
            """
            status = 'PENDING' and is_deleted = false
            and (next_retry_at is null or next_retry_at <= :now)
            and (claim_until is null or claim_until <= :now)
            """;

    @Query(
            value = "select id from outbox_event where " + DUE_EVENTS_CONDITION
                    + "order by created_at, id limit :batchSize",
            nativeQuery = true)
    List<Long> findDueEventIds(@Param("now") Instant now, @Param("batchSize") int batchSize);

    // Kiểm tra lại hạn và lease khi nhận từng sự kiện vì một instance khác có thể đã lấy ID trong lô này.
    @Query(
            value = "select * from outbox_event where id = :outboxId and " + DUE_EVENTS_CONDITION
                    + "for update skip locked",
            nativeQuery = true)
    Optional<OutboxEvent> findDueEventForUpdate(@Param("outboxId") long outboxId, @Param("now") Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            """
            select event from OutboxEvent event
            where event.id = :outboxId and event.claimToken = :claimToken and event.deleted = false
            """)
    Optional<OutboxEvent> findClaimedEventForUpdate(
            @Param("outboxId") long outboxId, @Param("claimToken") UUID claimToken);
}
