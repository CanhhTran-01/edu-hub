package com.eduhub.enrollment.api.dto.response;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class RegistrationResult {
    private boolean success;
    private String message;
    private EnrollmentResponse enrollment;
}
