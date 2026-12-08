package com.eduhub.notification.api.dto.request;

import lombok.Builder;

@Builder
public record SendAdmissionConfirmationEmailRequest(String recipient, String username) {}
