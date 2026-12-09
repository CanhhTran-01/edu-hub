package com.eduhub.notification.application.service;

import com.eduhub.notification.api.dto.request.SearchAdmissionNotificationsRequest;
import com.eduhub.notification.api.dto.response.AdmissionNotificationDetailResponse;
import com.eduhub.notification.api.dto.response.AdmissionNotificationProgressResponse;
import com.eduhub.notification.api.dto.response.AdmissionNotificationResponse;
import com.eduhub.notification.application.specification.AdmissionNotificationSpecification;
import com.eduhub.notification.domain.enums.NotificationDeliveryState;
import com.eduhub.notification.domain.model.QueuedAdmissionNotification;
import com.eduhub.notification.domain.policy.NotificationRetryPolicy;
import com.eduhub.notification.domain.repository.QueuedAdmissionNotificationRepository;
import com.eduhub.people.application.facade.PeopleFacade;
import com.eduhub.people.application.facade.dto.AdmissionStudentInfo;
import com.eduhub.shared.common.PageResponse;
import com.eduhub.shared.systemconfig.application.service.SystemConfigService;
import com.eduhub.shared.systemconfig.domain.enums.SystemConfigKey;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

/** Đọc hàng đợi theo tập hồ sơ nhập học đã được module Admission xác định. */
@Service
@RequiredArgsConstructor
public class QueuedAdmissionNotificationQueryService {
    private static final int QUERY_BATCH_SIZE = 500;

    private final QueuedAdmissionNotificationRepository notificationRepository;
    private final SystemConfigService systemConfigService;
    private final PeopleFacade.Admission peopleAdmissionFacade;

    public List<AdmissionNotificationResponse> findNotificationsByAdmissionIds(List<Long> admissionIds) {
        List<Long> distinctAdmissionIds = admissionIds.stream().distinct().toList();
        List<AdmissionNotificationResponse> notificationResponses = new ArrayList<>();

        for (int offset = 0; offset < distinctAdmissionIds.size(); offset += QUERY_BATCH_SIZE) {
            notificationRepository
                    .findByAdmissionIdInAndDeletedFalseOrderById(distinctAdmissionIds.subList(
                            offset, Math.min(offset + QUERY_BATCH_SIZE, distinctAdmissionIds.size())))
                    .stream()
                    .map(this::toAdmissionNotificationResponse)
                    .forEach(notificationResponses::add);
        }
        notificationResponses.sort(Comparator.comparing(AdmissionNotificationResponse::id));
        return List.copyOf(notificationResponses);
    }

    private AdmissionNotificationResponse toAdmissionNotificationResponse(QueuedAdmissionNotification notification) {
        return AdmissionNotificationResponse.builder()
                .id(notification.getId())
                .admissionId(notification.getAdmissionId())
                .state(notification.getState().name())
                .failureCount(notification.getFailureCount())
                .error(notification.getLastError())
                .build();
    }

    public AdmissionNotificationProgressResponse getNotificationProgress(
            Long planId, List<Long> admissionIds, boolean confirmationInProgress, boolean confirmationFinished) {
        Map<NotificationDeliveryState, Long> countsByDeliveryState = countNotificationsByDeliveryState(admissionIds);
        long sentCount = countsByDeliveryState.getOrDefault(NotificationDeliveryState.SENT, 0L);
        long pendingCount = countsByDeliveryState.getOrDefault(NotificationDeliveryState.PENDING, 0L);
        long retryWaitingCount = countsByDeliveryState.getOrDefault(NotificationDeliveryState.WAITING_RETRY, 0L);
        long permanentlyFailedCount =
                countsByDeliveryState.getOrDefault(NotificationDeliveryState.PERMANENTLY_FAILED, 0L);
        long skippedCount = countsByDeliveryState.getOrDefault(NotificationDeliveryState.SKIPPED, 0L);
        long completedCount = sentCount + permanentlyFailedCount + skippedCount;
        long totalNotifications = completedCount + pendingCount + retryWaitingCount;
        BigDecimal completionPercentage = totalNotifications == 0
                ? BigDecimal.ZERO
                : BigDecimal.valueOf(completedCount)
                        .multiply(BigDecimal.valueOf(100))
                        .divide(BigDecimal.valueOf(totalNotifications), 2, RoundingMode.HALF_UP);

        // Xác nhận đang chạy vẫn có thể thêm thông báo vào hàng đợi.
        boolean isComplete = !confirmationInProgress
                && completedCount == totalNotifications
                && (totalNotifications > 0 || confirmationFinished);
        return new AdmissionNotificationProgressResponse(
                planId,
                totalNotifications,
                sentCount,
                pendingCount,
                retryWaitingCount,
                permanentlyFailedCount,
                skippedCount,
                completedCount,
                completionPercentage,
                isComplete,
                systemConfigService.getSnapshot().getBoolean(SystemConfigKey.ADMISSION_NOTIFICATIONS_ENABLED));
    }

    private Map<NotificationDeliveryState, Long> countNotificationsByDeliveryState(List<Long> admissionIds) {
        List<Long> distinctAdmissionIds = admissionIds.stream().distinct().toList();
        Map<NotificationDeliveryState, Long> countsByDeliveryState = new EnumMap<>(NotificationDeliveryState.class);
        for (int offset = 0; offset < distinctAdmissionIds.size(); offset += QUERY_BATCH_SIZE) {
            notificationRepository
                    .countDeliveryStates(distinctAdmissionIds.subList(
                            offset, Math.min(offset + QUERY_BATCH_SIZE, distinctAdmissionIds.size())))
                    .forEach(deliveryCount -> countsByDeliveryState.merge(
                            NotificationRetryPolicy.classifyDeliveryState(
                                    deliveryCount.getState(), deliveryCount.getFailureCount()),
                            deliveryCount.getNotificationCount(),
                            Long::sum));
        }
        return countsByDeliveryState;
    }

    public PageResponse<AdmissionNotificationDetailResponse> searchNotifications(
            List<Long> admissionIds, SearchAdmissionNotificationsRequest request) {
        if (admissionIds.isEmpty()) {
            return PageResponse.<AdmissionNotificationDetailResponse>builder()
                    .content(List.of())
                    .pageNumber(request.getPage())
                    .pageSize(request.getSize())
                    .isLast(true)
                    .build();
        }
        var notificationPage = notificationRepository.findAll(
                AdmissionNotificationSpecification.inAdmissions(
                        admissionIds.stream().distinct().toList(), request.getDeliveryState()),
                PageRequest.of(
                        request.getPage(), request.getSize(), Sort.by("id").ascending()));
        List<QueuedAdmissionNotification> notificationsOnPage = notificationPage.getContent();
        Map<Long, AdmissionStudentInfo> studentsById = findStudentsForNotifications(notificationsOnPage);
        List<AdmissionNotificationDetailResponse> notificationDetails = notificationsOnPage.stream()
                .map(notification -> toNotificationDetail(notification, studentsById))
                .toList();
        return PageResponse.<AdmissionNotificationDetailResponse>builder()
                .content(notificationDetails)
                .pageNumber(notificationPage.getNumber())
                .pageSize(notificationPage.getSize())
                .totalElements(notificationPage.getTotalElements())
                .totalPages(notificationPage.getTotalPages())
                .isLast(notificationPage.isLast())
                .build();
    }

    private Map<Long, AdmissionStudentInfo> findStudentsForNotifications(
            List<QueuedAdmissionNotification> notifications) {
        Set<Long> studentIds = notifications.stream()
                .map(QueuedAdmissionNotification::getStudentId)
                .collect(Collectors.toSet());
        if (studentIds.isEmpty()) {
            return Map.of();
        }
        return peopleAdmissionFacade.findStudentsByIds(studentIds).stream()
                .collect(Collectors.toMap(AdmissionStudentInfo::getId, student -> student));
    }

    private AdmissionNotificationDetailResponse toNotificationDetail(
            QueuedAdmissionNotification notification, Map<Long, AdmissionStudentInfo> studentsById) {
        // Chỉ bản ghi còn chờ mới có lần gửi kế tiếp; trạng thái hiển thị không sửa trạng thái lưu DB.
        var student = studentsById.get(notification.getStudentId());
        var deliveryState =
                NotificationRetryPolicy.classifyDeliveryState(notification.getState(), notification.getFailureCount());
        boolean hasNextAttempt = deliveryState == NotificationDeliveryState.PENDING
                || deliveryState == NotificationDeliveryState.WAITING_RETRY;
        return new AdmissionNotificationDetailResponse(
                notification.getId(),
                notification.getAdmissionId(),
                notification.getStudentId(),
                student == null ? null : student.getFullName(),
                student == null ? null : student.getStudentCode(),
                deliveryState,
                notification.getFailureCount(),
                hasNextAttempt ? notification.getNextAttemptAt() : null,
                notification.getLastError(),
                notification.getUpdatedAt());
    }
}
