package com.eduhub.academic.application.facade.impl;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.eduhub.academic.api.dto.request.GpaGoalRequest;
import com.eduhub.academic.api.dto.request.GpaGoalRequest.CourseGradeConditionRequest;
import com.eduhub.academic.api.dto.request.GpaSimulationRequest;
import com.eduhub.academic.api.dto.request.GpaSimulationRequest.CourseAssumptionRequest;
import com.eduhub.academic.api.dto.request.GraduationGoalRequest;
import com.eduhub.academic.api.dto.request.PrerequisiteImpactRequest;
import com.eduhub.academic.application.exception.GpaSimulationException;
import com.eduhub.academic.application.exception.StudentAcademicException;
import com.eduhub.academic.application.service.StudentAcademicQueryService;
import com.eduhub.academic.application.service.StudentGpaGoalService;
import com.eduhub.academic.application.service.StudentGpaSimulationService;
import com.eduhub.academic.application.service.StudentGraduationGoalService;
import com.eduhub.academic.application.service.StudentPrerequisiteImpactService;
import com.eduhub.academic.application.validation.AcademicRequestValidator;
import com.eduhub.academic.domain.enums.CourseGradeComparison;
import com.eduhub.academic.domain.enums.PrerequisiteAnalysisScope;
import com.eduhub.shared.exception.ErrorCode;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import tools.jackson.databind.json.JsonMapper;

class AcademicFacadeRequestValidationTest {
    @AutoClose
    static final ValidatorFactory validatorFactory = Validation.buildDefaultValidatorFactory();

    private final AcademicRequestValidator requestValidator =
            new AcademicRequestValidator(validatorFactory.getValidator());
    private final Jwt principal =
            Jwt.withTokenValue("test").header("alg", "HS256").subject("student").build();

    @Test
    void gpaGoalValidatesCombinedConditionsAndPermitsRemovingByEnrollmentId() {
        var goalService = mock(StudentGpaGoalService.class);
        var facade = new AcademicGpaSimulationFacadeImpl(
                mock(StudentGpaSimulationService.class), goalService, requestValidator);
        var remove = new CourseGradeConditionRequest(null, 11L, CourseGradeComparison.REMOVE, null);
        var tooManyConditions = new GpaGoalRequest(
                "snapshot", Collections.nCopies(GpaGoalRequest.MAXIMUM_CONDITIONS, remove), List.of(remove));
        var missingCourse = new CourseGradeConditionRequest(" ", null, CourseGradeComparison.EXACT, "A");
        assertThatThrownBy(() -> facade.solveMyGpaGoal(principal, tooManyConditions))
                .isInstanceOfSatisfying(GpaSimulationException.class, exception -> {
                    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
                    assertThat(exception.getFieldErrors().getFirst().getField()).isEqualTo("conditions");
                });
        assertThatThrownBy(() -> facade.solveMyGpaGoal(
                        principal, new GpaGoalRequest("snapshot", List.of(), List.of(missingCourse))))
                .isInstanceOf(GpaSimulationException.class);
        verifyNoInteractions(goalService);

        var validRequest = new GpaGoalRequest("snapshot", List.of(), List.of(remove));
        facade.solveMyGpaGoal(principal, validRequest);
        verify(goalService).solveMyGpaGoal(principal, validRequest);
        assertThat(JsonMapper.builder().build().writeValueAsString(remove))
                .doesNotContain("courseIdentified", "gradeLetterPresentWhenRequired");
    }

    @Test
    void simulationChecksNestedAssumptionsOnDirectJavaCall() {
        var simulationService = mock(StudentGpaSimulationService.class);
        var facade = new AcademicGpaSimulationFacadeImpl(
                simulationService, mock(StudentGpaGoalService.class), requestValidator);
        var request = new GpaSimulationRequest(
                "a".repeat(64), List.of(new CourseAssumptionRequest(11L, new BigDecimal("2.501"))));

        assertThatThrownBy(() -> facade.previewMyGpa(principal, request))
                .isInstanceOfSatisfying(GpaSimulationException.class, exception -> {
                    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
                    assertThat(exception.getFieldErrors().getFirst().getField()).isEqualTo("assumptions[0].grade4");
                });
        verifyNoInteractions(simulationService);
    }

    @Test
    void prerequisiteChecksScopeWithoutRequiringAMissingCourseSelection() {
        var prerequisiteService = mock(StudentPrerequisiteImpactService.class);
        var facade = new AcademicPrerequisiteImpactFacadeImpl(prerequisiteService, requestValidator);

        assertThatThrownBy(() -> facade.analyzeMyPrerequisites(
                        principal,
                        new PrerequisiteImpactRequest(PrerequisiteAnalysisScope.SEMESTER_OVERVIEW, List.of("X"))))
                .isInstanceOfSatisfying(
                        StudentAcademicException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
        verifyNoInteractions(prerequisiteService);

        var courseSelection = new PrerequisiteImpactRequest(PrerequisiteAnalysisScope.COURSE_IMPACT, List.of());
        facade.analyzeMyPrerequisites(principal, courseSelection);
        verify(prerequisiteService).analyzeMyPrerequisites(principal, courseSelection);
    }

    @Test
    void graduationGoalRejectsBlankElectivesAndPermitsAnEmptyConfirmedSelection() {
        var graduationService = mock(StudentGraduationGoalService.class);
        var facade = new AcademicAdvisorFacadeImpl(
                mock(StudentAcademicQueryService.class), graduationService, Clock.systemUTC(), requestValidator);

        assertThatThrownBy(() -> facade.analyzeMyGraduationGoal(
                        principal, new GraduationGoalRequest(null, List.of("\t "), true)))
                .isInstanceOfSatisfying(
                        StudentAcademicException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
        verifyNoInteractions(graduationService);

        var confirmedSelection = new GraduationGoalRequest(null, List.of(), true);
        facade.analyzeMyGraduationGoal(principal, confirmedSelection);
        verify(graduationService).analyzeMyGraduationGoal(principal, confirmedSelection);
    }
}
