package com.eduhub.edu_hub.academic.domain.policy;

import static org.assertj.core.api.Assertions.*;

import com.eduhub.edu_hub.academic.domain.policy.AcademicPerformancePolicy.GradedAttempt;
import com.eduhub.edu_hub.academic.domain.policy.GraduationGoalPolicy.RemainingCourse;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class GraduationGoalPolicyTest {
    @Test
    void weightsCreditsAndUsesTheLowerBoundaryOfDisplayedTargetRounding() {
        var analysis = GraduationGoalPolicy.analyze(
                List.of(attempt(1, 1, 60, "2.7", true)),
                List.of(new RemainingCourse(2L, 60)),
                new BigDecimal("3.20"),
                new BigDecimal("4"));
        assertThat(analysis.requiredAverageGrade4()).isEqualByComparingTo("3.690000");
        assertThat(analysis.maximumPossibleGpa()).isEqualByComparingTo("3.35");
        assertThat(analysis.projectedGradedCredits()).isEqualTo(120);
        assertThat(analysis.meetsTargetAtMaximum()).isTrue();
    }

    @Test
    void retakeReplacesOldScoreAndOldCreditSnapshotInsteadOfAddingBothAttempts() {
        var analysis = GraduationGoalPolicy.analyze(
                List.of(attempt(1, 1, 2, "0", false), attempt(2, 2, 3, "3", true)),
                List.of(new RemainingCourse(1L, 3)),
                new BigDecimal("3.50"),
                new BigDecimal("4"));
        assertThat(analysis.projectedGradedCredits()).isEqualTo(6);
        assertThat(analysis.projectedPassedCredits()).isEqualTo(6);
        assertThat(analysis.maximumPossibleGpa()).isEqualByComparingTo("3.50");
        assertThat(analysis.requiredAverageGrade4()).isEqualByComparingTo("3.99");
    }

    @Test
    void targetCanBeReachedExactlyAtHalfUpBoundaryEvenWhenRawGpaIsLower() {
        var analysis = GraduationGoalPolicy.analyze(
                List.of(attempt(1, 1, 1, "2.39", true)),
                List.of(new RemainingCourse(2L, 1)),
                new BigDecimal("3.20"),
                new BigDecimal("4"));
        assertThat(analysis.maximumPossibleGpa()).isEqualByComparingTo("3.20");
        assertThat(analysis.requiredAverageGrade4()).isEqualByComparingTo("4");
        assertThat(analysis.meetsTargetAtMaximum()).isTrue();
        var below = GraduationGoalPolicy.analyze(
                List.of(attempt(1, 1, 1, "2.38", true)),
                List.of(new RemainingCourse(2L, 1)),
                new BigDecimal("3.20"),
                new BigDecimal("4"));
        assertThat(below.meetsTargetAtMaximum()).isFalse();
    }

    @Test
    void emptyRemainderKeepsFixedFAndDistinguishesZeroGpaFromNoGradedCredits() {
        var failed = GraduationGoalPolicy.analyze(
                List.of(attempt(1, 1, 3, "0", false)), List.of(), BigDecimal.ZERO, new BigDecimal("4"));
        assertThat(failed.maximumPossibleGpa()).isEqualByComparingTo("0");
        assertThat(failed.requiredAverageGrade4()).isNull();
        assertThat(failed.projectedPassedCredits()).isZero();
        assertThat(failed.meetsTargetAtMaximum()).isTrue();
        var empty = GraduationGoalPolicy.analyze(List.of(), List.of(), BigDecimal.ZERO, new BigDecimal("4"));
        assertThat(empty.maximumPossibleGpa()).isNull();
        assertThat(empty.meetsTargetAtMaximum()).isFalse();
    }

    @Test
    void rejectsDuplicateOrNonPositivePlannedCredits() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> GraduationGoalPolicy.analyze(
                        List.of(),
                        List.of(new RemainingCourse(1L, 3), new RemainingCourse(1L, 3)),
                        BigDecimal.ZERO,
                        BigDecimal.ONE));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> GraduationGoalPolicy.analyze(
                        List.of(), List.of(new RemainingCourse(1L, 0)), BigDecimal.ZERO, BigDecimal.ONE));
    }

    private GradedAttempt attempt(long enrollmentId, long subjectId, int credits, String grade, boolean passed) {
        return new GradedAttempt(
                enrollmentId,
                subjectId,
                credits,
                2026,
                1,
                LocalDateTime.of(2026, 1, 1, 0, 0),
                new BigDecimal(grade),
                passed);
    }
}
