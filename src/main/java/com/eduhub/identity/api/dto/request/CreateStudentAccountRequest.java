package com.eduhub.identity.api.dto.request;

import jakarta.validation.constraints.NotBlank;

public record CreateStudentAccountRequest(@NotBlank String username, String email) {}
