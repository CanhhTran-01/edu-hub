package com.eduhub.notification.application.service;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.eduhub.notification.domain.enums.NotificationStatus;
import com.eduhub.notification.domain.repository.QueuedAdmissionNotificationRepository;
import com.eduhub.shared.config.TimeConfig;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.UnexpectedRollbackException;

class AdmissionNotificationDispatchServiceTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-11-18T17:30:00Z"),
            new TimeConfig().applicationClock().getZone());
    private final QueuedAdmissionNotificationRepository notificationRepository =
            mock(QueuedAdmissionNotificationRepository.class);
    private final QueuedAdmissionNotificationSender notificationSender = mock(QueuedAdmissionNotificationSender.class);
    private final AdmissionNotificationDispatchService dispatchService =
            new AdmissionNotificationDispatchService(notificationRepository, notificationSender, CLOCK);

    @Test
    void schedulerSelectsPendingAndFailedBelowFourFailuresThenCallsSender() {
        when(notificationRepository.findDueNotificationIds(
                        anyList(), any(LocalDateTime.class), eq(4), any(Pageable.class)))
                .thenReturn(List.of(1L, 2L));

        dispatchService.sendDueNotifications();

        verify(notificationRepository)
                .findDueNotificationIds(
                        eq(List.of(NotificationStatus.PENDING, NotificationStatus.FAILED)),
                        eq(LocalDateTime.parse("2026-11-19T00:30:00")),
                        eq(4),
                        argThat(pageable -> pageable.getPageNumber() == 0 && pageable.getPageSize() == 100));
        var deliveryOrder = inOrder(notificationSender);
        deliveryOrder.verify(notificationSender).sendScheduledAttempt(1L);
        deliveryOrder.verify(notificationSender).sendScheduledAttempt(2L);
        verify(notificationSender, never()).sendInitialAttempt(anyLong());
    }

    @Test
    void continuesWithNextNotificationWhenAScheduledAttemptRollsBack() {
        when(notificationRepository.findDueNotificationIds(
                        anyList(), any(LocalDateTime.class), eq(4), any(Pageable.class)))
                .thenReturn(List.of(1L, 2L));
        doThrow(new UnexpectedRollbackException("Transaction rolled back"))
                .when(notificationSender)
                .sendScheduledAttempt(1L);

        dispatchService.sendDueNotifications();

        var deliveryOrder = inOrder(notificationSender);
        deliveryOrder.verify(notificationSender).sendScheduledAttempt(1L);
        deliveryOrder.verify(notificationSender).sendScheduledAttempt(2L);
    }

    @Test
    void emptyQueueDoesNotAttemptDelivery() {
        when(notificationRepository.findDueNotificationIds(
                        anyList(), any(LocalDateTime.class), eq(4), any(Pageable.class)))
                .thenReturn(List.of());

        dispatchService.sendDueNotifications();

        verifyNoInteractions(notificationSender);
    }
}
