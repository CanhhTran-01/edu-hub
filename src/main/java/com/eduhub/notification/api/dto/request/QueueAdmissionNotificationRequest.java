package com.eduhub.notification.api.dto.request;

import lombok.Builder;

@Builder
public record QueueAdmissionNotificationRequest(
        Long admissionId, Long studentId, String recipient, boolean reEnrollment) {}
