package com.eduhub.identity.api.dto.request;

import jakarta.validation.constraints.NotBlank;

public record CreateLecturerAccountRequest(@NotBlank String username, String email) {}
