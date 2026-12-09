package com.eduhub.academic.application.facade.impl;

import com.eduhub.academic.api.dto.request.GpaGoalRequest;
import com.eduhub.academic.api.dto.request.GpaSimulationRequest;
import com.eduhub.academic.api.dto.response.GpaGoalResponse;
import com.eduhub.academic.api.dto.response.GpaSimulationPreviewResponse;
import com.eduhub.academic.api.dto.response.GpaSimulationSnapshotResponse;
import com.eduhub.academic.application.facade.AcademicFacade;
import com.eduhub.academic.application.service.StudentGpaGoalService;
import com.eduhub.academic.application.service.StudentGpaSimulationService;
import com.eduhub.academic.application.validation.AcademicRequestValidator;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AcademicGpaSimulationFacadeImpl implements AcademicFacade.GpaSimulation {
    private final StudentGpaSimulationService simulationService;
    private final StudentGpaGoalService goalService;
    private final AcademicRequestValidator requestValidator;

    @Override
    public GpaSimulationSnapshotResponse findMySnapshot(Jwt principal) {
        return simulationService.findMySnapshot(principal);
    }

    @Override
    public GpaSimulationPreviewResponse previewMyGpa(Jwt principal, GpaSimulationRequest request) {
        if (principal != null) requestValidator.validateSimulationRequest(request);
        return simulationService.previewMyGpa(principal, request);
    }

    @Override
    public GpaGoalResponse solveMyGpaGoal(Jwt principal, GpaGoalRequest request) {
        if (principal != null) requestValidator.validateGpaGoalRequest(request);
        return goalService.solveMyGpaGoal(principal, request);
    }
}
