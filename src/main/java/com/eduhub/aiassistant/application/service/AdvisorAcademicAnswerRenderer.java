package com.eduhub.aiassistant.application.service;

import com.eduhub.academic.api.dto.response.AcademicProgressResponse;
import com.eduhub.academic.api.dto.response.AdvisorAcademicProfileResponse;
import com.eduhub.academic.api.dto.response.GpaGoalResponse;
import com.eduhub.academic.api.dto.response.GpaSimulationPreviewResponse;
import com.eduhub.academic.api.dto.response.GraduationGoalResponse;
import com.eduhub.academic.api.dto.response.PrerequisiteImpactResponse;
import com.eduhub.academic.domain.enums.AcademicRequirementStatus;
import com.eduhub.academic.domain.enums.CourseGradeComparison;
import com.eduhub.academic.domain.enums.GpaGoalStatus;
import com.eduhub.academic.domain.enums.GraduationGoalStatus;
import com.eduhub.academic.domain.enums.PrerequisiteAnalysisStatus;
import com.eduhub.enrollment.api.dto.response.MinimumExamScoreResponse;
import com.eduhub.enrollment.domain.enums.MinimumExamScoreStatus;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/** Dựng văn bản học vụ từ kết quả đã xác minh để dùng trong câu trả lời và lịch sử Advisor. */
final class AdvisorAcademicAnswerRenderer {
    private AdvisorAcademicAnswerRenderer() {}

    static String renderAcademicProgress(AcademicProgressResponse progress) {
        var text = new StringBuilder("Đánh giá học tập theo kết quả thật:\nGPA tích lũy: ")
                .append(displayNumber(progress.cumulativeGpa()))
                .append("\nTín chỉ tích lũy: ")
                .append(displayNumber(progress.accumulatedCredits()))
                .append("\nTín chỉ còn thiếu so với ngưỡng: ")
                .append(displayNumber(progress.creditsToRequirement()))
                .append("\nTín chỉ chưa đạt theo lượt tính GPA mới nhất: ")
                .append(displayNumber(progress.latestFailedCredits()))
                .append("\nSố môn có nhiều lượt học trong lịch sử đang quản lý: ")
                .append(progress.observedRetakenSubjectCount());
        if (progress.completedSemesterGpaChange() != null)
            text.append("\nChênh lệch GPA hai kỳ đã kết thúc và đủ điểm gần nhất: ")
                    .append(displayNumber(progress.completedSemesterGpaChange()));
        else text.append("\nChưa đủ hai kỳ kết thúc, đủ điểm và lịch sử đầy đủ để kết luận xu hướng.");
        for (var semester : progress.semesters().stream().limit(50).toList()) {
            text.append("\n- ")
                    .append(semester.semesterName())
                    .append(": GPA ")
                    .append(displayNumber(semester.semesterGpa()))
                    .append(", có kết quả ")
                    .append(semester.gradedCourseCount())
                    .append('/')
                    .append(semester.courseCount())
                    .append(" lượt");
            if (!semester.resultsComplete()) text.append("; số liệu kỳ mới có một phần kết quả");
        }
        for (var course : progress.latestFailedCourses().stream().limit(50).toList())
            text.append("\n- Lượt mới nhất chưa đạt: ")
                    .append(course.subjectCode())
                    .append(" — ")
                    .append(course.subjectName())
                    .append(" (")
                    .append(course.credits())
                    .append(" tín chỉ)");
        return text.append('\n')
                .append(progress.message())
                .append('\n')
                .append(Objects.requireNonNullElse(progress.scopeNotice(), ""))
                .toString();
    }

    static String renderGraduationGoal(GraduationGoalResponse goal) {
        var text = new StringBuilder("Phân tích mục tiêu GPA tốt nghiệp:\n").append(goal.message());
        text.append("\nMục tiêu đã lưu: ")
                .append(displayNumber(goal.targetGpa()))
                .append("\nGPA tích lũy hiện tại: ")
                .append(displayNumber(goal.cumulativeGpa()));
        if (goal.remainingCredits() != null)
            text.append("\nTín chỉ của các lượt học còn lại trong kế hoạch: ").append(goal.remainingCredits());
        if (goal.projectedGradedCredits() != null)
            text.append("\nTín chỉ tính GPA sau thay thế các lượt học lại: ").append(goal.projectedGradedCredits());
        if (goal.requiredAverageGrade4() != null)
            text.append("\nMốc trung bình hệ bốn cần ở phần còn lại: ")
                    .append(displayNumber(goal.requiredAverageGrade4()));
        if (goal.maximumPossibleGpa() != null)
            text.append("\nGPA tối đa theo kế hoạch: ")
                    .append(displayNumber(goal.maximumPossibleGpa()))
                    .append(" (các môn còn lại cùng đạt hệ bốn ")
                    .append(displayNumber(goal.maximumGrade4()))
                    .append(')');
        if (goal.status() == GraduationGoalStatus.NEEDS_CLARIFICATION) {
            for (var course : goal.availableElectiveCourses().stream().limit(50).toList())
                text.append("\n- Tự chọn: ")
                        .append(course.subjectCode())
                        .append(" — ")
                        .append(course.subjectName())
                        .append(" (")
                        .append(course.credits())
                        .append(" tín chỉ)");
        }
        for (var course : goal.remainingCourses().stream().limit(50).toList()) {
            text.append("\n- ")
                    .append(course.subjectCode())
                    .append(" — ")
                    .append(course.subjectName())
                    .append(": ")
                    .append(course.credits())
                    .append(" tín chỉ");
            if (course.replacedEnrollmentId() != null)
                text.append("; học lại thay lượt cũ ")
                        .append(course.replacedCredits())
                        .append(" tín chỉ, điểm ")
                        .append(displayNumber(course.replacedGrade4()));
        }
        return text.append('\n').append(goal.scopeNotice()).toString();
    }

    static String renderGpaGoal(GpaGoalResponse goal) {
        var text = new StringBuilder("Kỳ tính: ")
                .append(goal.snapshot().semester().getSemesterName())
                .append('\n')
                .append(goal.message());
        if (goal.snapshot().semesterTargetGpa() != null)
            text.append("\nMục tiêu GPA kỳ đã dùng: ")
                    .append(displayNumber(goal.snapshot().semesterTargetGpa()));
        appendGpaConditions(text, goal);
        if (goal.preview() != null) appendGpaPreview(text, goal);
        if (goal.status() == GpaGoalStatus.INFEASIBLE)
            text.append("\nGPA kỳ tối đa theo các điều kiện: ")
                    .append(displayNumber(goal.maximumPossibleSemesterGpa()));
        return text.toString();
    }

    private static void appendGpaConditions(StringBuilder text, GpaGoalResponse goal) {
        if (!goal.conditions().isEmpty()) {
            text.append("\nĐiều kiện đang áp dụng:");
            for (var condition : goal.conditions()) {
                String comparison =
                        switch (condition.comparison()) {
                            case EXACT -> "đúng";
                            case AT_MOST -> "tối đa";
                            case AT_LEAST -> "ít nhất";
                            default -> "cần làm rõ";
                        };
                text.append("\n- ")
                        .append(condition.courseReference())
                        .append(": ")
                        .append(comparison)
                        .append(' ')
                        .append(condition.gradeLetter());
            }
        }
    }

    private static void appendGpaPreview(StringBuilder text, GpaGoalResponse goal) {
        var preview = goal.preview();
        text.append("\nGPA kỳ theo phương án: ").append(displayNumber(preview.semesterGpa()));
        for (var course : preview.courses().stream().limit(50).toList()) {
            appendGpaCourse(text, goal, course);
        }
        if (preview.courses().size() > 50) text.append("\nXem đầy đủ các môn trong bảng phương án.");
        if (preview.courses().stream().anyMatch(course -> course.grade4().signum() == 0))
            text.append(
                    "\nPhương án vẫn có F do điểm đã công bố hoặc điều kiện bắt buộc; không đồng nghĩa mọi môn đều đạt.");
        if (preview.cumulativeGpa() != null)
            text.append("\nGPA tích lũy dự kiến đến cuối kỳ: ").append(displayNumber(preview.cumulativeGpa()));
        if (!preview.historyComplete()) text.append('\n').append(preview.scopeNotice());
        text.append("\nĐây là phương án giả định, chưa phải điểm thực và chưa chứng minh mục tiêu tốt nghiệp.");
    }

    private static void appendGpaCourse(
            StringBuilder text, GpaGoalResponse goal, GpaSimulationPreviewResponse.CourseResponse course) {
        String letters = String.join("/", course.gradeLetters());
        var exact = goal.conditions().stream()
                .filter(condition -> condition.enrollmentId().equals(course.enrollmentId())
                        && condition.comparison() == CourseGradeComparison.EXACT)
                .findFirst();
        if (exact.isPresent() && !course.hasPublishedGrade())
            letters = exact.get().gradeLetter();
        text.append("\n- ")
                .append(course.subjectCode())
                .append(" — ")
                .append(course.subjectName())
                .append(": ")
                .append(letters.isBlank() ? displayNumber(course.grade4()) : letters)
                .append(" (")
                .append(displayNumber(course.grade4()))
                .append(", ")
                .append(course.hasPublishedGrade() ? "điểm đã công bố" : "giả định")
                .append(')');
    }

    static String renderPrerequisiteImpact(PrerequisiteImpactResponse response) {
        var text = new StringBuilder("Phân tích tiên quyết");
        if (response.semester() != null)
            text.append(" — ").append(response.semester().getSemesterName());
        text.append('\n').append(response.message());
        for (var course : response.courses().stream().limit(50).toList()) {
            appendPrerequisiteCourse(text, course);
        }
        if (!response.historyComplete() || !response.graphComplete())
            text.append('\n').append(response.scopeNotice());
        if (response.status() == PrerequisiteAnalysisStatus.SEARCH_LIMIT_REACHED)
            text.append("\nĐã chạm giới hạn số môn/chuỗi cần duyệt; phần chưa xét không được coi là thỏa mãn.");
        return text.toString();
    }

    private static void appendPrerequisiteCourse(
            StringBuilder text, PrerequisiteImpactResponse.CourseImpactResponse course) {
        text.append("\n\n")
                .append(Objects.requireNonNullElse(course.subject().subjectCode(), "Môn chưa rõ mã"))
                .append(" — ")
                .append(course.subject().subjectName())
                .append(
                        course.registeredInCurrentSemester()
                                ? " (đăng ký kỳ hiện tại)"
                                : " (môn CTĐT, không phải lượt đăng ký kỳ này)")
                .append("\nTiên quyết trước kỳ: ")
                .append(requirementStatusLabel(course.prerequisiteStatus()));
        appendCoursePrerequisites(text, course);
        if (!course.failureAssumptionApplicable()) {
            text.append("\nĐã có kết quả đạt; giả định trượt không làm mất môn tiên quyết đã hoàn thành.");
        } else {
            text.append("\nẢnh hưởng khi không đạt: ").append(requirementStatusLabel(course.impactStatus()));
            appendDependencyPaths(text, "Trực tiếp", course.directImpacts());
            appendDependencyPaths(text, "Gián tiếp", course.indirectImpacts());
            if (course.impactStatus() == AcademicRequirementStatus.SATISFIED
                    && course.directImpacts().isEmpty()
                    && course.indirectImpacts().isEmpty())
                text.append("\nKhông thấy môn chưa đạt nào bị ảnh hưởng trong phạm vi đã xác minh.");
        }
    }

    private static void appendCoursePrerequisites(
            StringBuilder text, PrerequisiteImpactResponse.CourseImpactResponse course) {
        if (course.prerequisites().isEmpty())
            text.append("\nKhông có cạnh tiên quyết được cung cấp trong phạm vi dữ liệu.");
        else
            for (var requirement : course.prerequisites())
                text.append("\n- ")
                        .append(Objects.requireNonNullElse(
                                requirement.subject().subjectCode(),
                                requirement.subject().subjectName()))
                        .append(": ")
                        .append(
                                requirement.passedBeforeSemester() == null
                                        ? "chưa đủ lịch sử"
                                        : requirement.passedBeforeSemester() ? "đã đạt trước kỳ" : "chưa đạt trước kỳ");
    }

    private static void appendDependencyPaths(
            StringBuilder text, String label, List<PrerequisiteImpactResponse.DependencyImpactResponse> impacts) {
        for (var impact : impacts.stream().limit(20).toList())
            text.append("\n- ")
                    .append(label)
                    .append(": ")
                    .append(impact.path().stream()
                            .map(subject -> Objects.requireNonNullElse(subject.subjectCode(), subject.subjectName()))
                            .collect(Collectors.joining(" → ")))
                    .append(
                            impact.status() == AcademicRequirementStatus.INSUFFICIENT_DATA
                                    ? " (chưa đủ lịch sử để xác nhận)"
                                    : "");
        if (impacts.size() > 20) text.append("\nXem thêm các chuỗi trong bảng kết quả.");
    }

    private static String requirementStatusLabel(AcademicRequirementStatus status) {
        return switch (status) {
            case SATISFIED -> "Thỏa mãn trong phạm vi đã xác minh";
            case BLOCKED -> "Vướng tiên quyết";
            case INSUFFICIENT_DATA -> "Chưa đủ dữ liệu";
        };
    }

    static String renderExamScore(MinimumExamScoreResponse response) {
        var text = new StringBuilder("Tính điểm thi tối thiểu\n").append(response.message());
        if (response.componentScore1() != null)
            text.append("\nTP1 đã nhập: ").append(displayNumber(response.componentScore1()));
        if (response.componentScore2() != null)
            text.append("\nTP2 đã nhập: ").append(displayNumber(response.componentScore2()));
        if (response.targetGradeLetter() != null)
            text.append("\nMục tiêu: từ ").append(response.targetGradeLetter()).append(" trở lên");
        if (response.processScore() != null)
            text.append("\nĐiểm quá trình sau làm tròn: ").append(displayNumber(response.processScore()));
        if (response.gradeThresholds() != null) {
            for (var threshold : response.gradeThresholds()) {
                text.append("\n").append(threshold.targetGradeLetter()).append(": ");
                if (threshold.reachable()) {
                    text.append(displayNumber(threshold.minimumExamScoreTwoDecimals()));
                } else {
                    text.append("Chưa thể đạt kể cả khi thi 10");
                }
            }
        } else if (response.status() == MinimumExamScoreStatus.SOLVED) {
            text.append("\nĐiểm thi tối thiểu (bước 0,001): ")
                    .append(displayNumber(response.minimumExamScore()))
                    .append("\nNếu chỉ nhập hai chữ số thập phân: ")
                    .append(displayNumber(response.minimumExamScoreTwoDecimals()))
                    .append("\nTổng kết tại ngưỡng tối thiểu: ")
                    .append(displayNumber(response.achievedCourseScore10()))
                    .append(" — ")
                    .append(response.achievedGradeLetter());
        } else if (response.status() == MinimumExamScoreStatus.UNREACHABLE) {
            text.append("\nTổng kết tối đa khi thi 10: ")
                    .append(displayNumber(response.maximumCourseScore10()))
                    .append(" — ")
                    .append(response.maximumGradeLetter());
        }
        text.append("\nĐây là tính thử từ TP1/TP2 đã nhập; không thay đổi điểm thật.");
        return text.toString();
    }

    static String renderAcademicProfile(AdvisorAcademicProfileResponse profile) {
        return "GPA tích lũy: " + displayNumber(profile.cumulativeGpa())
                + "\nGPA kỳ hiện tại: " + displayNumber(profile.currentSemesterGpa())
                + "\nTín chỉ tích lũy: " + displayNumber(profile.accumulatedCredits())
                + "\nTín chỉ yêu cầu tốt nghiệp: " + displayNumber(profile.requiredGraduationCredits())
                + "\nTín chỉ đăng ký kỳ hiện tại: " + displayNumber(profile.currentRegisteredCredits())
                + "\nMục tiêu GPA tốt nghiệp đã lưu: "
                + (profile.graduationTargetGpa() == null ? "chưa đặt" : displayNumber(profile.graduationTargetGpa()))
                + "\nMục tiêu GPA kỳ mặc định đã lưu: "
                + (profile.semesterTargetGpa() == null ? "chưa đặt" : displayNumber(profile.semesterTargetGpa()))
                + "\nSố học phần đã có kết quả trong kỳ: " + profile.currentSemesterGradedCourseCount()
                + "/" + profile.currentSemesterCourseCount()
                + (profile.historyComplete() ? "" : "\nChưa đủ lịch sử để kết luận số liệu tích lũy toàn khóa.")
                + "\n" + Objects.requireNonNullElse(profile.scopeNotice(), "");
    }

    private static String displayNumber(Number number) {
        if (number == null) return "chưa đủ dữ liệu";
        return number instanceof BigDecimal decimal ? decimal.toPlainString().replace('.', ',') : number.toString();
    }
}
