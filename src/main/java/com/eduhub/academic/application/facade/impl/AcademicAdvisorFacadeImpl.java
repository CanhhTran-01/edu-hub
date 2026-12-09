package com.eduhub.academic.application.facade.impl;

import com.eduhub.academic.api.dto.request.GraduationGoalRequest;
import com.eduhub.academic.api.dto.response.AcademicProgressResponse;
import com.eduhub.academic.api.dto.response.AdvisorAcademicProfileResponse;
import com.eduhub.academic.api.dto.response.GraduationGoalResponse;
import com.eduhub.academic.application.facade.AcademicFacade;
import com.eduhub.academic.application.service.StudentAcademicQueryService;
import com.eduhub.academic.application.service.StudentGraduationGoalService;
import com.eduhub.academic.application.validation.AcademicRequestValidator;
import java.time.Clock;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

/** Dùng lại snapshot đọc và quy tắc GPA của Academic, chỉ chiếu các trường Advisor cần. */
@Service
@RequiredArgsConstructor
public class AcademicAdvisorFacadeImpl implements AcademicFacade.Advisor {
    private final StudentAcademicQueryService academicQueryService;
    private final StudentGraduationGoalService graduationGoalService;
    private final Clock clock;
    private final AcademicRequestValidator requestValidator;

    @Override
    public AcademicProgressResponse findMyAcademicProgress(Jwt principal) {
        return academicQueryService.findMyAcademicProgress(principal);
    }

    @Override
    public GraduationGoalResponse analyzeMyGraduationGoal(Jwt principal, GraduationGoalRequest request) {
        if (principal != null) requestValidator.validateGraduationGoalRequest(request);
        return graduationGoalService.analyzeMyGraduationGoal(principal, request);
    }

    @Override
    public AdvisorAcademicProfileResponse findMyAcademicProfile(Jwt principal) {
        var overview = academicQueryService.findMyAcademicOverview(principal);
        var semester = overview.currentSemester();
        return new AdvisorAcademicProfileResponse(
                semester == null ? null : semester.getId(),
                semester == null ? null : semester.getSemesterName(),
                overview.cumulativeGpa(),
                overview.currentSemesterGpa(),
                overview.accumulatedCredits(),
                overview.requiredGraduationCredits(),
                overview.currentRegisteredCredits(),
                overview.student().targetGpa(),
                overview.student().semesterTargetGpa(),
                overview.currentSemesterCourseCount(),
                overview.currentSemesterGradedCourseCount(),
                overview.historyComplete(),
                overview.scopeNotice(),
                LocalDateTime.now(clock));
    }
}
