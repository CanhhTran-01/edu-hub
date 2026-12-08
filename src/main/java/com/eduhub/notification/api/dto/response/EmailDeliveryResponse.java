package com.eduhub.notification.api.dto.response;

import lombok.Builder;

@Builder
public record EmailDeliveryResponse(boolean sent, String error) {}
