package com.eduhub.notification.application.facade.impl;

import com.eduhub.notification.api.dto.request.QueueAdmissionNotificationRequest;
import com.eduhub.notification.api.dto.request.SearchAdmissionNotificationsRequest;
import com.eduhub.notification.api.dto.response.AdmissionNotificationDetailResponse;
import com.eduhub.notification.api.dto.response.AdmissionNotificationProgressResponse;
import com.eduhub.notification.api.dto.response.AdmissionNotificationResponse;
import com.eduhub.notification.application.event.AdmissionNotificationQueued;
import com.eduhub.notification.application.facade.NotificationFacade;
import com.eduhub.notification.application.service.QueuedAdmissionNotificationQueryService;
import com.eduhub.notification.domain.enums.AdmissionNotificationKind;
import com.eduhub.notification.domain.enums.NotificationStatus;
import com.eduhub.notification.domain.model.QueuedAdmissionNotification;
import com.eduhub.notification.domain.repository.QueuedAdmissionNotificationRepository;
import com.eduhub.shared.common.PageResponse;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdmissionNotificationQueueFacadeImpl implements NotificationFacade.AdmissionQueue {
    private final QueuedAdmissionNotificationRepository notificationRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;
    private final QueuedAdmissionNotificationQueryService notificationQueryService;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Long enqueueAdmissionNotification(QueueAdmissionNotificationRequest request) {
        // Tham gia transaction của bên gọi: không lưu hàng đợi hay gửi mail nếu nhập học rollback.
        QueuedAdmissionNotification queuedNotification = createQueuedNotification(request);
        notificationRepository.saveAndFlush(queuedNotification);

        eventPublisher.publishEvent(new AdmissionNotificationQueued(queuedNotification.getId()));
        return queuedNotification.getId();
    }

    private QueuedAdmissionNotification createQueuedNotification(QueueAdmissionNotificationRequest request) {
        return QueuedAdmissionNotification.builder()
                .admissionId(request.admissionId())
                .studentId(request.studentId())
                .recipient(request.recipient())
                .nextAttemptAt(LocalDateTime.now(clock))
                .kind(
                        request.reEnrollment()
                                ? AdmissionNotificationKind.RE_ENROLLMENT
                                : AdmissionNotificationKind.INITIAL_ACCOUNT)
                .state(request.recipient() == null ? NotificationStatus.SKIPPED : NotificationStatus.PENDING)
                .lastError(request.recipient() == null ? "NO_EMAIL" : null)
                .build();
    }

    @Override
    public List<AdmissionNotificationResponse> findNotificationsByAdmissionIds(List<Long> admissionIds) {
        return notificationQueryService.findNotificationsByAdmissionIds(admissionIds);
    }

    @Override
    public AdmissionNotificationProgressResponse getNotificationProgress(
            Long planId, List<Long> admissionIds, boolean confirmationInProgress, boolean confirmationFinished) {
        return notificationQueryService.getNotificationProgress(
                planId, admissionIds, confirmationInProgress, confirmationFinished);
    }

    @Override
    public PageResponse<AdmissionNotificationDetailResponse> searchNotifications(
            List<Long> admissionIds, SearchAdmissionNotificationsRequest request) {
        return notificationQueryService.searchNotifications(admissionIds, request);
    }
}
