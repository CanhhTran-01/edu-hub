package com.eduhub.academic.application.facade.impl;

import com.eduhub.academic.api.dto.request.PrerequisiteImpactRequest;
import com.eduhub.academic.api.dto.response.PrerequisiteImpactResponse;
import com.eduhub.academic.application.facade.AcademicFacade;
import com.eduhub.academic.application.service.StudentPrerequisiteImpactService;
import com.eduhub.academic.application.validation.AcademicRequestValidator;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AcademicPrerequisiteImpactFacadeImpl implements AcademicFacade.Prerequisites {
    private final StudentPrerequisiteImpactService prerequisiteService;
    private final AcademicRequestValidator requestValidator;

    @Override
    public PrerequisiteImpactResponse analyzeMyPrerequisites(Jwt principal, PrerequisiteImpactRequest request) {
        if (principal != null) requestValidator.validatePrerequisiteImpactRequest(request);
        return prerequisiteService.analyzeMyPrerequisites(principal, request);
    }
}
