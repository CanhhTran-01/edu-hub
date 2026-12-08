package com.eduhub.identity.api.dto.response;

public record AccountNotificationResponse(Long userId, boolean emailSent, String emailError) {}
