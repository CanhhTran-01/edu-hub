package com.eduhub.edu_hub.academic.domain.policy;

import com.eduhub.edu_hub.academic.domain.policy.AcademicPerformancePolicy.GradedAttempt;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** Tính cận GPA cho một kế hoạch xác định; học lại thay cả điểm và tín chỉ của lượt cũ. */
public final class GraduationGoalPolicy {
    private static final BigDecimal GPA_ROUNDING_HALF_STEP = new BigDecimal("0.005");
    private static final int REQUIRED_AVERAGE_SCALE = 6;

    private GraduationGoalPolicy() {}

    public record RemainingCourse(Long subjectId, int credits) {}

    public record GoalAnalysis(
            int remainingCredits,
            int projectedGradedCredits,
            int projectedPassedCredits,
            BigDecimal requiredAverageGrade4,
            BigDecimal maximumPossibleGpa,
            boolean meetsTargetAtMaximum) {}

    public static GoalAnalysis analyze(
            Collection<GradedAttempt> history,
            List<RemainingCourse> remainingCourses,
            BigDecimal targetGpa,
            BigDecimal maximumGrade4) {
        var latestAttempts = AcademicPerformancePolicy.selectLatestAttemptsBySubject(history);
        Set<Long> remainingSubjectIds = new HashSet<>();
        int remainingCredits = 0;
        for (var course : remainingCourses) {
            if (course.subjectId() == null || course.credits() <= 0 || !remainingSubjectIds.add(course.subjectId()))
                throw new IllegalArgumentException("Kế hoạch phải có môn duy nhất và tín chỉ dương");
            remainingCredits = Math.addExact(remainingCredits, course.credits());
        }
        var fixedAttempts = latestAttempts.stream()
                .filter(attempt -> !remainingSubjectIds.contains(attempt.subjectId()))
                .toList();
        int projectedCredits =
                Math.addExact(AcademicPerformancePolicy.calculateGradedCredits(fixedAttempts), remainingCredits);
        BigDecimal fixedWeightedScore = fixedAttempts.stream()
                .map(attempt -> attempt.courseScore4().multiply(BigDecimal.valueOf(attempt.credits())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal maximumWeightedScore =
                fixedWeightedScore.add(maximumGrade4.multiply(BigDecimal.valueOf(remainingCredits)));
        BigDecimal maximumGpa =
                AcademicPerformancePolicy.calculateGpaFromWeightedScore(maximumWeightedScore, projectedCredits);
        // Đối chiếu GPA đã HALF_UP hai chữ số; dùng đúng cận dưới của khoảng làm tròn để không báo bất khả thi sai.
        BigDecimal targetThreshold = targetGpa.subtract(GPA_ROUNDING_HALF_STEP).max(BigDecimal.ZERO);
        BigDecimal requiredAverage = remainingCredits == 0
                ? null
                : targetThreshold
                        .multiply(BigDecimal.valueOf(projectedCredits))
                        .subtract(fixedWeightedScore)
                        .max(BigDecimal.ZERO)
                        .divide(BigDecimal.valueOf(remainingCredits), REQUIRED_AVERAGE_SCALE, RoundingMode.CEILING);
        return new GoalAnalysis(
                remainingCredits,
                projectedCredits,
                Math.addExact(AcademicPerformancePolicy.calculateAccumulatedCredits(fixedAttempts), remainingCredits),
                requiredAverage,
                maximumGpa,
                maximumGpa != null && maximumGpa.compareTo(targetGpa) >= 0);
    }
}
