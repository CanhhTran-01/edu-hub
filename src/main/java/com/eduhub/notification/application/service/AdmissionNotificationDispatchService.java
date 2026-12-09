package com.eduhub.notification.application.service;

import static com.eduhub.notification.domain.policy.NotificationRetryPolicy.MAX_DELIVERY_ATTEMPTS;

import com.eduhub.notification.domain.enums.NotificationStatus;
import com.eduhub.notification.domain.repository.QueuedAdmissionNotificationRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/** Tải thông báo đến hạn và gọi sender để mỗi lần gửi dùng transaction riêng. */
@Service
@RequiredArgsConstructor
@Slf4j
public class AdmissionNotificationDispatchService {
    private static final int DISPATCH_BATCH_SIZE = 100;

    private final QueuedAdmissionNotificationRepository notificationRepository;
    private final QueuedAdmissionNotificationSender notificationSender;
    private final Clock clock;

    public void sendDueNotifications() {
        // Không mở transaction bao quanh cả lô; sender vẫn đi qua Spring proxy với REQUIRES_NEW.
        for (Long notificationId : notificationRepository.findDueNotificationIds(
                List.of(NotificationStatus.PENDING, NotificationStatus.FAILED),
                LocalDateTime.now(clock),
                MAX_DELIVERY_ATTEMPTS,
                PageRequest.of(0, DISPATCH_BATCH_SIZE))) {

            try {
                notificationSender.sendScheduledAttempt(
                        notificationId); //  lấy các thông báo đến hạn gửi, gọi sender từng cái
            } catch (RuntimeException exception) {
                // Lỗi khi khóa hoặc commit một bản ghi không cản các transaction còn lại trong lô.
                log.warn(
                        "Scheduled admission notification attempt failed: notificationId={}, failureType={}",
                        notificationId,
                        exception.getClass().getSimpleName());
            }
        }
    }
}
