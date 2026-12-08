package com.eduhub.enrollment.api.dto.response;

import com.eduhub.curriculum.api.dto.response.SubjectSimpleResponse;
import com.eduhub.scheduling.api.dto.response.ModuleClassResponse;
import java.util.List;

public record EnrollmentRegistrationOptionsResponse(
        Long semesterId,
        boolean registrationAllowed,
        int registeredCredits,
        int minimumCredits,
        int maximumCredits,
        List<String> warnings,
        EnrollmentScopeResponse scope,
        List<RegistrationClassResponse> moduleClasses,
        List<EnrollmentResponse> enrollments) {

    public record RegistrationClassResponse(
            ModuleClassResponse moduleClass,
            boolean prerequisitesMet,
            List<SubjectSimpleResponse> missingPrerequisites) {}
}
