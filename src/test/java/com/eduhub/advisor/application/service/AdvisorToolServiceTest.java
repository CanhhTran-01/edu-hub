package com.eduhub.advisor.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.eduhub.academic.api.dto.request.GpaGoalRequest;
import com.eduhub.academic.api.dto.request.GpaGoalRequest.CourseGradeConditionRequest;
import com.eduhub.academic.api.dto.request.GraduationGoalRequest;
import com.eduhub.academic.api.dto.response.*;
import com.eduhub.academic.api.dto.response.GpaGoalResponse;
import com.eduhub.academic.api.dto.response.GpaSimulationSnapshotResponse;
import com.eduhub.academic.api.dto.response.GraduationGoalResponse;
import com.eduhub.academic.api.dto.response.PrerequisiteImpactResponse;
import com.eduhub.academic.application.exception.GpaSimulationException;
import com.eduhub.academic.application.facade.AcademicFacade;
import com.eduhub.academic.domain.enums.*;
import com.eduhub.advisor.infrastructure.adapter.AiTokenCounter;
import com.eduhub.advisor.infrastructure.config.AiAdvisorProperties;
import com.eduhub.enrollment.api.dto.request.MinimumExamScoreRequest;
import com.eduhub.enrollment.api.dto.response.MinimumExamScoreResponse;
import com.eduhub.enrollment.application.facade.EnrollmentFacade;
import com.eduhub.enrollment.domain.enums.MinimumExamScoreStatus;
import com.eduhub.scheduling.api.dto.response.SemesterResponse;
import com.eduhub.shared.exception.ErrorCode;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.security.oauth2.jwt.Jwt;

class AdvisorToolServiceTest {
    AiAccessService access = mock(AiAccessService.class);
    AcademicFacade.Advisor academic = mock(AcademicFacade.Advisor.class);
    AcademicFacade.GpaSimulation simulation = mock(AcademicFacade.GpaSimulation.class);
    AcademicFacade.Prerequisites prerequisites = mock(AcademicFacade.Prerequisites.class);
    EnrollmentFacade.ExamScore examScores = mock(EnrollmentFacade.ExamScore.class);
    AdvisorToolService service = new AdvisorToolService(
            access, academic, mock(AcademicKnowledgeSearchService.class), simulation, prerequisites, examScores);
    Clock clock = Clock.fixed(Instant.parse("2026-11-27T00:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
    Jwt principal = Jwt.withTokenValue("token")
            .header("alg", "HS256")
            .subject("student")
            .build();

    @Test
    void followUpUsesFreshSnapshotAndOnlyInheritsExplicitConditions() {
        var previous = goal(2L);
        var execution = execution(previous);
        when(simulation.findMySnapshot(principal)).thenReturn(snapshot(2L, "b".repeat(64)));
        when(simulation.solveMyGpaGoal(eq(principal), any())).thenReturn(goal(2L));
        var change = new CourseGradeConditionRequest("Y", null, CourseGradeComparison.AT_MOST, "C");
        service.solveGpaGoal(execution, List.of(change), false);
        var request = ArgumentCaptor.forClass(GpaGoalRequest.class);
        verify(simulation).solveMyGpaGoal(eq(principal), request.capture());
        assertThat(request.getValue().snapshotRef()).isEqualTo("b".repeat(64));
        assertThat(request.getValue().existingConditions()).isEqualTo(previous.conditions());
        assertThat(request.getValue().conditionChanges()).containsExactly(change);
        assertThat(execution.getGpaGoal()).isNotNull();
    }

    @Test
    void changedSemesterAsksBeforeCarryingOldEnrollmentConditionsIntoTheNewTerm() {
        var execution = execution(goal(1L));
        when(simulation.findMySnapshot(principal)).thenReturn(snapshot(2L, "b".repeat(64)));
        var response = service.solveGpaGoal(execution, List.of(), false);
        assertThat(response.status()).isEqualTo(GpaGoalStatus.NEEDS_CLARIFICATION);
        assertThat(response.snapshot().semester().getId()).isEqualTo(2L);
        assertThat(response.conditions()).isEmpty();
        verify(simulation, never()).solveMyGpaGoal(any(), any());
    }

    @Test
    void explicitResetStartsFromCurrentSemesterWithoutInheritedConditions() {
        var execution = execution(goal(1L));
        when(simulation.findMySnapshot(principal)).thenReturn(snapshot(2L, "b".repeat(64)));
        when(simulation.solveMyGpaGoal(eq(principal), any())).thenReturn(goal(2L));
        service.solveGpaGoal(execution, List.of(), true);
        var request = ArgumentCaptor.forClass(GpaGoalRequest.class);
        verify(simulation).solveMyGpaGoal(eq(principal), request.capture());
        assertThat(request.getValue().existingConditions()).isEmpty();
        assertThat(request.getValue().conditionChanges()).isEmpty();
    }

    @Test
    void graduationFollowUpKeepsOnlyExplicitSelectionAndAlwaysCallsFreshFacade() {
        var execution = execution(null);
        var previous = graduationGoal();
        execution.recordGraduationGoal(previous);
        when(academic.analyzeMyGraduationGoal(eq(principal), any())).thenReturn(graduationGoal());
        service.analyzeGraduationGoal(execution, List.of(), false, false);
        var request = ArgumentCaptor.forClass(GraduationGoalRequest.class);
        verify(academic).analyzeMyGraduationGoal(eq(principal), request.capture());
        assertThat(request.getValue().expectedCurriculumId()).isEqualTo(5L);
        assertThat(request.getValue().electiveCourseReferences()).containsExactly("S2");
        assertThat(request.getValue().electiveSelectionConfirmed()).isTrue();
    }

    @Test
    void changingElectivesDoesNotInheritConfirmationAndResetCanExplicitlyClearThePlan() {
        var execution = execution(null);
        execution.recordGraduationGoal(graduationGoal());
        when(academic.analyzeMyGraduationGoal(eq(principal), any())).thenReturn(graduationGoal());
        service.analyzeGraduationGoal(execution, List.of("S3"), false, false);
        service.analyzeGraduationGoal(execution, List.of(), true, true);
        var request = ArgumentCaptor.forClass(GraduationGoalRequest.class);
        verify(academic, times(2)).analyzeMyGraduationGoal(eq(principal), request.capture());
        assertThat(request.getAllValues().getFirst().electiveSelectionConfirmed())
                .isFalse();
        assertThat(request.getAllValues().getLast().expectedCurriculumId()).isNull();
        assertThat(request.getAllValues().getLast().electiveCourseReferences()).isEmpty();
        assertThat(request.getAllValues().getLast().electiveSelectionConfirmed())
                .isTrue();
    }

    @Test
    void failedNewGraduationAnalysisDoesNotExposeEarlierSuccessAsTheNewResult() {
        var execution = execution(null);
        execution.recordGraduationGoal(graduationGoal());
        when(academic.analyzeMyGraduationGoal(eq(principal), any())).thenThrow(new IllegalStateException());
        assertThatThrownBy(() -> service.analyzeGraduationGoal(execution, List.of(), false, false))
                .isInstanceOf(IllegalStateException.class);
        assertThat(execution.getGraduationGoal()).isNull();
        assertThat(execution.hasAttemptedGraduationGoalAnalysis()).isTrue();
        assertThat(execution.getGraduationContext()).isNotNull();
    }

    private GraduationGoalResponse graduationGoal() {
        return GraduationGoalResponse.builder()
                .status(GraduationGoalStatus.ANALYZED)
                .curriculumId(5L)
                .electiveCourseReferences(List.of("S2"))
                .electiveSelectionConfirmed(true)
                .pendingElectiveCourseReferences(List.of())
                .availableElectiveCourses(List.of())
                .remainingCourses(List.of())
                .calculatedAt(LocalDateTime.now(clock))
                .build();
    }

    private AdvisorChatExecution execution(GpaGoalResponse previous) {
        return new AdvisorChatExecution(
                UUID.randomUUID(),
                7L,
                principal,
                "Y tối đa C",
                new ChatHistoryService.ConversationContext(3L, 11L, List.of(), previous),
                "qwen3:8b",
                false,
                new AiAdvisorProperties(),
                mock(AiTokenCounter.class),
                clock);
    }

    @Test
    void failedNewAttemptDoesNotExposeThePreviousSuccessfulResultAsTheNewAnswer() {
        var execution = execution(null);
        var earlierGoal = goal(2L);
        execution.recordGpaGoal(earlierGoal);
        when(simulation.findMySnapshot(principal))
                .thenThrow(new GpaSimulationException(ErrorCode.GPA_SIMULATION_SNAPSHOT_CHANGED));
        assertThatThrownBy(() -> service.solveGpaGoal(execution, List.of(), false))
                .isInstanceOf(GpaSimulationException.class);
        assertThat(execution.getGpaGoal()).isNull();
        assertThat(execution.getGpaContext()).isSameAs(earlierGoal);
        assertThat(execution.hasAttemptedGpaGoalSearch()).isTrue();
    }

    private GpaGoalResponse goal(Long semesterId) {
        return GpaGoalResponse.builder()
                .status(GpaGoalStatus.SOLVED)
                .snapshot(snapshot(semesterId, "a".repeat(64)))
                .conditions(List.of(new CourseGradeConditionRequest("X", 1L, CourseGradeComparison.EXACT, "B")))
                .pendingConditions(List.of())
                .calculatedAt(LocalDateTime.now(clock))
                .build();
    }

    @Test
    void examFollowUpKeepsOtherInputsAndAcceptsZeroAsAnExplicitChange() {
        var execution = examExecution();
        when(examScores.solveMinimumExamScore(any())).thenReturn(previousExam());
        service.solveExamScore(execution, BigDecimal.ZERO, null, null, false);
        var request = ArgumentCaptor.forClass(MinimumExamScoreRequest.class);
        verify(examScores).solveMinimumExamScore(request.capture());
        assertThat(request.getValue().componentScore1()).isZero();
        assertThat(request.getValue().componentScore2()).isEqualByComparingTo("7");
        assertThat(request.getValue().targetGradeLetter()).isEqualTo("A");
        verifyNoInteractions(academic, simulation, prerequisites);
    }

    @ParameterizedTest
    @CsvSource({"A, A+", "A+, A", "B, B+", "B+, B", "C, C+", "C+, C", "D, D+", "D+, D", "F, D"})
    void explicitExamTargetTakesPriorityOverTheModelsToolArgument(String requestedGrade, String modelGrade) {
        var execution =
                examExecution("TP1 là 8.00, TP2 là 8.00, cần thi bao nhiêu điểm để đạt " + requestedGrade + "?");
        var componentScore = new BigDecimal("8.00");
        when(examScores.solveMinimumExamScore(any())).thenReturn(previousExam());

        service.solveExamScore(execution, componentScore, componentScore, modelGrade, true);

        verify(examScores)
                .solveMinimumExamScore(new MinimumExamScoreRequest(componentScore, componentScore, requestedGrade));
    }

    @Test
    void explicitFollowUpTargetReplacesPreviousTargetAndKeepsPreviousScores() {
        var execution = examExecution("Vậy nếu muốn `d +` thì sao?");
        var previous = previousExam();
        when(examScores.solveMinimumExamScore(any())).thenReturn(previous);

        service.solveExamScore(execution, null, null, null, false);

        verify(examScores)
                .solveMinimumExamScore(
                        new MinimumExamScoreRequest(previous.componentScore1(), previous.componentScore2(), "D+"));
    }

    @Test
    void comparisonDoesNotForceTheFirstMentionedGradeAsTheOnlyTarget() {
        var execution = examExecution("Với TP1 và TP2 đều là 8, so sánh điểm thi để đạt C và C+.");
        var componentScore = new BigDecimal("8");
        when(examScores.solveMinimumExamScore(any())).thenReturn(previousExam());

        service.solveExamScore(execution, componentScore, componentScore, null, true);

        verify(examScores).solveMinimumExamScore(new MinimumExamScoreRequest(componentScore, componentScore, null));
    }

    @Test
    void newScoresDoNotCarryAnOldTargetAndResetDoesNotCarryMissingScores() {
        when(examScores.solveMinimumExamScore(any())).thenReturn(previousExam());
        service.solveExamScore(examExecution(), BigDecimal.TEN, BigDecimal.ZERO, null, false);
        service.solveExamScore(examExecution(), null, null, "B", true);
        var request = ArgumentCaptor.forClass(MinimumExamScoreRequest.class);
        verify(examScores, times(2)).solveMinimumExamScore(request.capture());
        assertThat(request.getAllValues())
                .containsExactly(
                        new MinimumExamScoreRequest(BigDecimal.TEN, BigDecimal.ZERO, null),
                        new MinimumExamScoreRequest(null, null, "B"));
    }

    @Test
    void prerequisiteToolReadsFreshDataAndDoesNotModifyGpaAssumptions() {
        var execution = execution(goal(2L));
        var response = PrerequisiteImpactResponse.builder()
                .status(PrerequisiteAnalysisStatus.COMPLETED)
                .scope(PrerequisiteAnalysisScope.COURSE_IMPACT)
                .courses(List.of())
                .courseReferences(List.of("S1"))
                .pendingCourseReferences(List.of())
                .calculatedAt(LocalDateTime.now(clock))
                .build();
        when(prerequisites.analyzeMyPrerequisites(eq(principal), any())).thenReturn(response);
        assertThat(service.analyzePrerequisiteImpact(execution, PrerequisiteAnalysisScope.COURSE_IMPACT, List.of("S1")))
                .isSameAs(response);
        assertThat(execution.getGpaContext().conditions()).hasSize(1);
        assertThat(execution.getPrerequisiteImpact()).isSameAs(response);
        verifyNoInteractions(simulation, examScores);
    }

    @Test
    void cancelledExamCalculationRejectsItsLateResult() {
        var execution = examExecution();
        when(examScores.solveMinimumExamScore(any())).thenAnswer(invocation -> {
            execution.cancel("USER_REQUEST");
            return previousExam();
        });
        assertThatThrownBy(() -> service.solveExamScore(execution, null, BigDecimal.TEN, null, false))
                .isInstanceOf(AdvisorChatExecution.AdvisorExecutionStoppedException.class);
        assertThat(execution.getExamScore()).isNull();
    }

    private MinimumExamScoreResponse previousExam() {
        return MinimumExamScoreResponse.builder()
                .status(MinimumExamScoreStatus.SOLVED)
                .subjectName("Giải tích 1")
                .componentScore1(new BigDecimal("8"))
                .componentScore2(new BigDecimal("7"))
                .targetGradeLetter("A")
                .calculatedAt(LocalDateTime.now(clock))
                .build();
    }

    private AdvisorChatExecution examExecution() {
        return examExecution("TP1 là 0 thì sao?");
    }

    private AdvisorChatExecution examExecution(String question) {
        return new AdvisorChatExecution(
                UUID.randomUUID(),
                7L,
                principal,
                question,
                new ChatHistoryService.ConversationContext(3L, 11L, List.of(), null, null, previousExam()),
                "qwen3:8b",
                false,
                new AiAdvisorProperties(),
                mock(AiTokenCounter.class),
                clock);
    }

    private GpaSimulationSnapshotResponse snapshot(Long semesterId, String reference) {
        return GpaSimulationSnapshotResponse.builder()
                .snapshotRef(reference)
                .observedAt(LocalDateTime.now(clock))
                .semester(SemesterResponse.builder()
                        .id(semesterId)
                        .semesterName("Kỳ " + semesterId)
                        .build())
                .build();
    }
}
