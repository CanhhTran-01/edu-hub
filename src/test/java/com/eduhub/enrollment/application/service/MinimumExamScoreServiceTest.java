package com.eduhub.enrollment.application.service;

import static org.assertj.core.api.Assertions.*;

import com.eduhub.enrollment.api.dto.request.MinimumExamScoreRequest;
import com.eduhub.enrollment.application.exception.EnrollmentException;
import com.eduhub.enrollment.domain.enums.MinimumExamScoreStatus;
import com.eduhub.enrollment.domain.policy.CourseGradePolicy.GradeBand;
import com.eduhub.enrollment.infrastructure.config.CourseGradeSettings;
import com.eduhub.shared.exception.ErrorCode;
import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MinimumExamScoreServiceTest {
    CourseGradeSettings settings = new CourseGradeSettings();
    Clock clock = Clock.fixed(Instant.parse("2026-11-27T00:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
    MinimumExamScoreService service = new MinimumExamScoreService(settings, clock);

    @BeforeEach
    void prepare() {
        settings.setGradeScale(List.of(
                band("0", "F", "0"),
                band("4", "D", "1"),
                band("7", "B", "3"),
                band("8.5", "A", "3.8"),
                band("9", "A+", "4")));
    }

    @Test
    void usesUserInputsWithoutRequiringATargetProfileSemesterOrEnrollment() {
        var response = service.solveMinimumExamScore(new MinimumExamScoreRequest(decimal("8"), decimal("7"), " a "));
        assertThat(response.status()).isEqualTo(MinimumExamScoreStatus.SOLVED);
        assertThat(response.minimumExamScore()).isEqualByComparingTo("8.943");
        assertThat(response.targetGradeLetter()).isEqualTo("A");
        assertThat(response.calculatedAt()).isEqualTo(LocalDateTime.of(2026, 11, 27, 7, 0));
        assertThat(response.gradeScale().bands()).hasSize(5);
        assertThat(response.gradeScale().bands().get(3).grade4()).isEqualByComparingTo("3.8");
        assertThat(response.gradeScale().bands().getLast().grade4()).isEqualByComparingTo("4");
    }

    @Test
    void missingValuesAndUnfilledPlaceholdersAskInsteadOfBecomingZero() {
        for (var request : List.of(
                new MinimumExamScoreRequest(decimal("8"), null, null),
                new MinimumExamScoreRequest(null, decimal("7"), "A"),
                new MinimumExamScoreRequest(decimal("8"), decimal("7"), "…"))) {
            var response = service.solveMinimumExamScore(request);
            assertThat(response.status()).isEqualTo(MinimumExamScoreStatus.NEEDS_CLARIFICATION);
            assertThat(response.minimumExamScore()).isNull();
        }
    }

    @Test
    void invalidScoresAndUnknownLettersAreExplainedAsClarifications() {
        assertThat(service.solveMinimumExamScore(new MinimumExamScoreRequest(decimal("10.001"), decimal("7"), "A"))
                        .message())
                .contains("từ 0 đến 10");
        assertThat(service.solveMinimumExamScore(new MinimumExamScoreRequest(decimal("8"), decimal("7"), "C"))
                        .status())
                .isEqualTo(MinimumExamScoreStatus.NEEDS_CLARIFICATION);
    }

    @Test
    void usesTheCurrentScaleForEveryCalculationAndDoesNotInventAFallbackScale() {
        settings.setGradeScale(List.of(band("0", "F", "0"), band("4", "D", "1"), band("8", "A", "4")));
        assertThat(service.solveMinimumExamScore(new MinimumExamScoreRequest(decimal("8"), decimal("7"), "A"))
                        .minimumExamScore())
                .isEqualByComparingTo("8.229");
        settings.setGradeScale(List.of());
        assertThatThrownBy(() ->
                        service.solveMinimumExamScore(new MinimumExamScoreRequest(decimal("8"), decimal("7"), "A")))
                .isInstanceOfSatisfying(EnrollmentException.class, failure -> assertThat(failure.getErrorCode())
                        .isEqualTo(ErrorCode.COURSE_GRADE_CONFIGURATION_INVALID));
    }

    @Test
    void returnsEveryConfiguredThresholdFromTwoScores() {
        var response = service.solveMinimumExamScore(new MinimumExamScoreRequest(decimal("8"), decimal("7"), null));

        assertThat(response.status()).isEqualTo(MinimumExamScoreStatus.SOLVED);
        assertThat(response.subjectName()).isNull();
        assertThat(response.targetGradeLetter()).isNull();
        assertThat(response.processScore()).isEqualByComparingTo("7.3");
        assertThat(response.gradeThresholds())
                .extracting(threshold -> threshold.targetGradeLetter())
                .containsExactly("A+", "A", "B", "D", "F");
        var gradeAPlus = response.gradeThresholds().getFirst();
        assertThat(gradeAPlus.reachable()).isTrue();
        assertThat(gradeAPlus.minimumExamScore()).isEqualByComparingTo("9.658");
        var gradeA = response.gradeThresholds().get(1);
        assertThat(gradeA.reachable()).isTrue();
        assertThat(gradeA.minimumExamScore()).isEqualByComparingTo("8.943");
        assertThat(gradeA.minimumExamScoreTwoDecimals()).isEqualByComparingTo("8.95");

        var zeroScores =
                service.solveMinimumExamScore(new MinimumExamScoreRequest(BigDecimal.ZERO, BigDecimal.ZERO, null));
        var unreachableAPlus = zeroScores.gradeThresholds().getFirst();
        assertThat(unreachableAPlus.reachable()).isFalse();
        assertThat(unreachableAPlus.minimumExamScore()).isNull();
        assertThat(unreachableAPlus.minimumExamScoreTwoDecimals()).isNull();
    }

    private GradeBand band(String score, String letter, String points) {
        return new GradeBand(decimal(score), letter, decimal(points));
    }

    private BigDecimal decimal(String number) {
        return new BigDecimal(number);
    }
}
