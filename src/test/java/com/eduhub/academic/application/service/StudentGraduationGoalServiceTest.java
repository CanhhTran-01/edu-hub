package com.eduhub.academic.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.eduhub.academic.api.dto.response.GraduationGoalResponse;
import com.eduhub.academic.api.dto.request.GraduationGoalRequest;
import com.eduhub.academic.application.exception.StudentAcademicException;
import com.eduhub.academic.domain.enums.GraduationGoalStatus;
import com.eduhub.curriculum.api.dto.response.StudentCurriculumResponse;
import com.eduhub.curriculum.api.dto.response.StudentCurriculumResponse.*;
import com.eduhub.curriculum.application.facade.CurriculumFacade;
import com.eduhub.curriculum.domain.enums.SubjectType;
import com.eduhub.curriculum.domain.enums.TrainingType;
import com.eduhub.curriculum.domain.enums.*;
import com.eduhub.enrollment.api.dto.response.*;
import com.eduhub.enrollment.api.dto.response.CourseGradeScaleResponse;
import com.eduhub.enrollment.api.dto.response.PassedSubjectSemesterResponse;
import com.eduhub.enrollment.api.dto.response.StudentLearningHistoryResponse;
import com.eduhub.enrollment.api.dto.response.StudentLearningHistoryResponse.LearningRecordResponse;
import com.eduhub.enrollment.application.facade.EnrollmentFacade;
import com.eduhub.enrollment.domain.enums.EnrollmentStatus;
import com.eduhub.identity.api.dto.response.UserInfoResponse;
import com.eduhub.identity.application.facade.IdentityFacade;
import com.eduhub.people.api.dto.response.StudentAcademicProfileResponse;
import com.eduhub.people.application.facade.PeopleFacade;
import com.eduhub.people.domain.enums.StudentActivityStatus;
import com.eduhub.scheduling.api.dto.response.SemesterResponse;
import com.eduhub.scheduling.application.facade.SchedulingFacade;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class StudentGraduationGoalServiceTest {
    IdentityFacade identity = mock(IdentityFacade.class);
    PeopleFacade.Academic people = mock(PeopleFacade.Academic.class);
    EnrollmentFacade.StudentRecords records = mock(EnrollmentFacade.StudentRecords.class);
    EnrollmentFacade.GradeScale gradeScale = mock(EnrollmentFacade.GradeScale.class);
    CurriculumFacade.Academic curriculum = mock(CurriculumFacade.Academic.class);
    SchedulingFacade.AcademicCalendar calendar = mock(SchedulingFacade.AcademicCalendar.class);
    Clock clock = Clock.fixed(Instant.parse("2026-11-30T01:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
    StudentGraduationGoalService service =
            new StudentGraduationGoalService(identity, people, records, gradeScale, curriculum, calendar, clock);
    Jwt principal = Jwt.withTokenValue("test")
            .header("alg", "HS256")
            .subject("student")
            .claim("token_use", "ACCESS")
            .build();

    @BeforeEach
    void sources() {
        when(identity.requireCurrentUser(principal))
                .thenReturn(UserInfoResponse.builder().id(7L).role("STUDENT").build());
        profile("3.50");
        history(true, List.of());
        when(calendar.findSemestersByIds(any()))
                .thenReturn(List.of(semester(1, 2025), semester(2, 2026), semester(3, 2027)));
        when(gradeScale.findCurrentGradeScale())
                .thenReturn(new CourseGradeScaleResponse(List.of(
                        new CourseGradeScaleResponse.GradeBandResponse(BigDecimal.ZERO, "F", BigDecimal.ZERO),
                        new CourseGradeScaleResponse.GradeBandResponse(new BigDecimal("4"), "D", BigDecimal.ONE),
                        new CourseGradeScaleResponse.GradeBandResponse(
                                new BigDecimal("9"), "A+", new BigDecimal("4")))));
        curriculum(
                9,
                List.of(
                        subject(1, SubjectType.REQUIRED),
                        subject(2, SubjectType.REQUIRED),
                        subject(3, SubjectType.REQUIRED)));
    }

    @Test
    void retakeUsesNewCatalogCreditsAndKeepsCompletedResultsFixed() {
        history(
                true,
                List.of(
                        course(10, 1, 1, 2, EnrollmentStatus.FAILED, "0"),
                        course(11, 2, 2, 3, EnrollmentStatus.COMPLETED, "3")));
        var goal = analyze(List.of(), false);
        assertThat(goal.status()).isEqualTo(GraduationGoalStatus.ANALYZED);
        assertThat(goal.remainingCredits()).isEqualTo(6);
        assertThat(goal.projectedGradedCredits()).isEqualTo(9);
        assertThat(goal.maximumPossibleGpa()).isEqualByComparingTo("3.67");
        assertThat(goal.remainingCourses())
                .extracting(GraduationGoalResponse.RemainingCourseResponse::subjectId)
                .containsExactly(1L, 3L);
        assertThat(goal.remainingCourses().getFirst().replacedCredits()).isEqualTo(2);
        verify(records).findLearningHistory(99L);
    }

    @Test
    void pendingRetakeKeepsItsRegisteredCreditSnapshot() {
        curriculum(4, List.of(subject(1, SubjectType.REQUIRED)));
        history(
                true,
                List.of(
                        course(10, 1, 1, 2, EnrollmentStatus.FAILED, "0"),
                        course(11, 1, 2, 4, EnrollmentStatus.REGISTERED, null)));
        var goal = analyze(List.of(), false);
        assertThat(goal.remainingCredits()).isEqualTo(4);
        assertThat(goal.projectedGradedCredits()).isEqualTo(4);
        assertThat(goal.remainingCourses().getFirst().registeredEnrollmentId()).isEqualTo(11);
    }

    @Test
    void electiveCatalogueIsNotAutomaticallyTurnedIntoRequiredCourses() {
        curriculum(
                6,
                List.of(
                        subject(1, SubjectType.REQUIRED),
                        subject(2, SubjectType.ELECTIVE),
                        subject(3, SubjectType.ELECTIVE)));
        assertThat(analyze(List.of(), false).status()).isEqualTo(GraduationGoalStatus.NEEDS_CLARIFICATION);
        verifyNoInteractions(gradeScale);
        var goal = analyze(List.of("S2"), true);
        assertThat(goal.status()).isEqualTo(GraduationGoalStatus.ANALYZED);
        assertThat(goal.remainingCourses())
                .extracting(GraduationGoalResponse.RemainingCourseResponse::subjectId)
                .containsExactly(1L, 2L);
        assertThat(goal.electiveCourseReferences()).containsExactly("S2");
        assertThat(analyze(List.of("không khớp"), true).status()).isEqualTo(GraduationGoalStatus.NEEDS_CLARIFICATION);
    }

    @Test
    void explicitEmptyElectivePlanStillHasToCoverRequiredCredits() {
        curriculum(6, List.of(subject(1, SubjectType.REQUIRED), subject(2, SubjectType.ELECTIVE)));
        var goal = analyze(List.of(), true);
        assertThat(goal.status()).isEqualTo(GraduationGoalStatus.NEEDS_CLARIFICATION);
        assertThat(goal.maximumPossibleGpa()).isNull();
        assertThat(goal.requiredAverageGrade4()).isNull();
    }

    @Test
    void missingHistoryDoesNotBecomeZeroGpaAndMissingGraduationTargetDoesNotUseSemesterTarget() {
        history(false, List.of());
        var incomplete = analyze(List.of(), false);
        assertThat(incomplete.status()).isEqualTo(GraduationGoalStatus.DATA_INCOMPLETE);
        assertThat(incomplete.cumulativeGpa()).isNull();
        assertThat(incomplete.currentGradedCredits()).isNull();
        history(true, List.of());
        profile(null);
        assertThat(analyze(List.of(), false).status()).isEqualTo(GraduationGoalStatus.TARGET_NOT_SET);
        profile("0");
        assertThat(analyze(List.of(), false).status()).isEqualTo(GraduationGoalStatus.ANALYZED);
    }

    @Test
    void futurePassingResultDoesNotRemoveRemainingCourseOrRepairCurrentGpa() {
        curriculum(3, List.of(subject(1, SubjectType.REQUIRED)));
        history(
                true,
                List.of(
                        course(10, 1, 1, 2, EnrollmentStatus.FAILED, "0"),
                        course(11, 1, 3, 3, EnrollmentStatus.COMPLETED, "4")));
        when(records.findPassedSubjectSemesters(99L)).thenReturn(List.of(new PassedSubjectSemesterResponse(1L, 3L)));
        var goal = analyze(List.of(), false);
        assertThat(goal.cumulativeGpa()).isEqualByComparingTo("0");
        assertThat(goal.remainingCourses()).hasSize(1);
        assertThat(goal.remainingCourses().getFirst().replacedEnrollmentId()).isEqualTo(10);
    }

    @Test
    void registeredFutureRetakeKeepsItsCreditSnapshotWhileFutureGradesRemainExcluded() {
        curriculum(4, List.of(subject(1, SubjectType.REQUIRED)));
        history(
                true,
                List.of(
                        course(10, 1, 1, 2, EnrollmentStatus.FAILED, "0"),
                        course(11, 1, 3, 4, EnrollmentStatus.REGISTERED, null)));
        var goal = analyze(List.of(), false);
        assertThat(goal.remainingCredits()).isEqualTo(4);
        assertThat(goal.remainingCourses().getFirst().registeredEnrollmentId()).isEqualTo(11L);
        assertThat(goal.cumulativeGpa()).isEqualByComparingTo("0");
    }

    @Test
    void fixedResultsCanProveTheGraduationGoalUnreachableInThisPlan() {
        curriculum(
                9,
                List.of(
                        subject(1, SubjectType.REQUIRED),
                        subject(2, SubjectType.REQUIRED),
                        subject(3, SubjectType.REQUIRED)));
        history(
                true,
                List.of(
                        course(10, 1, 1, 3, EnrollmentStatus.COMPLETED, "1"),
                        course(11, 2, 2, 3, EnrollmentStatus.COMPLETED, "1")));
        var goal = analyze(List.of(), false);
        assertThat(goal.status()).isEqualTo(GraduationGoalStatus.UNREACHABLE);
        assertThat(goal.maximumPossibleGpa()).isEqualByComparingTo("2.00");
        assertThat(goal.meetsTargetAtMaximum()).isFalse();
    }

    @Test
    void hiddenPassingResultPreventsUnsupportedImprovementPlan() {
        when(records.findPassedSubjectSemesters(99L)).thenReturn(List.of(new PassedSubjectSemesterResponse(1L, 1L)));
        assertThat(analyze(List.of(), false).status()).isEqualTo(GraduationGoalStatus.DATA_INCOMPLETE);
        verifyNoInteractions(gradeScale);
    }

    @Test
    void changedCurriculumDoesNotSilentlyReuseConfirmedElectives() {
        var goal = service.analyzeMyGraduationGoal(principal, new GraduationGoalRequest(999L, List.of(), true));
        assertThat(goal.status()).isEqualTo(GraduationGoalStatus.NEEDS_CLARIFICATION);
        assertThat(goal.electiveSelectionConfirmed()).isFalse();
    }

    @Test
    void rejectsMissingPrincipalAndNonStudentBeforeReadingProfiles() {
        assertThatThrownBy(
                        () -> service.analyzeMyGraduationGoal(null, new GraduationGoalRequest(null, List.of(), false)))
                .isInstanceOf(StudentAcademicException.class);
        when(identity.requireCurrentUser(principal))
                .thenReturn(UserInfoResponse.builder().id(7L).role("LECTURER").build());
        clearInvocations(people);
        assertThatThrownBy(() -> analyze(List.of(), false)).isInstanceOf(StudentAcademicException.class);
        verifyNoInteractions(people);
    }

    private GraduationGoalResponse analyze(
            List<String> electives, boolean confirmed) {
        return service.analyzeMyGraduationGoal(principal, new GraduationGoalRequest(null, electives, confirmed));
    }

    private void profile(String target) {
        when(people.findStudentByUserId(7L))
                .thenReturn(new StudentAcademicProfileResponse(
                        99L,
                        "PRIVATE_CODE",
                        "PRIVATE_NAME",
                        3L,
                        "Ngành",
                        4L,
                        "K8",
                        "Lớp",
                        TrainingType.CHINH_QUY,
                        2025,
                        StudentActivityStatus.STUDYING,
                        target == null ? null : new BigDecimal(target),
                        new BigDecimal("4"),
                        null,
                        null));
    }

    private void history(boolean complete, List<LearningRecordResponse> courses) {
        when(records.findLearningHistory(99L))
                .thenReturn(new StudentLearningHistoryResponse(complete, 2020, "Phạm vi lịch sử", Set.of(), courses));
    }

    private void curriculum(int requiredCredits, List<PlannedSubjectResponse> subjects) {
        when(curriculum.findCurriculum(3L, 4L, TrainingType.CHINH_QUY))
                .thenReturn(Optional.of(new StudentCurriculumResponse(
                        5L,
                        "CT",
                        "CTĐT",
                        3L,
                        "Ngành",
                        4L,
                        "K8",
                        "CHINH_QUY",
                        8,
                        requiredCredits,
                        subjects.size() * 3,
                        List.of(new PlannedSemesterResponse(1, subjects)))));
    }

    private PlannedSubjectResponse subject(long id, SubjectType type) {
        return new PlannedSubjectResponse(id, "S" + id, "Môn " + id, 3, type);
    }

    private SemesterResponse semester(long id, int year) {
        return SemesterResponse.builder()
                .id(id)
                .startDate(LocalDate.of(year, 1, 1))
                .endDate(LocalDate.of(year, 12, 31))
                .build();
    }

    private LearningRecordResponse course(
            long id, long subjectId, long semesterId, int credits, EnrollmentStatus status, String grade) {
        return new LearningRecordResponse(
                id,
                100L,
                "MC",
                subjectId,
                "S" + subjectId,
                "Môn " + subjectId,
                semesterId,
                semesterId == 1 ? 2025 : semesterId == 2 ? 2026 : 2027,
                1,
                credits,
                LocalDateTime.of(2025, 1, 1, 0, 0),
                status,
                null,
                null,
                null,
                null,
                null,
                grade == null ? null : "F",
                grade == null ? null : new BigDecimal(grade),
                null,
                null,
                true);
    }
}
