package com.eduhub.scheduling.api.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public record ApplyTimetablePlanRequest(@NotNull @PositiveOrZero Long expectedRevision) {}
