package com.eduhub.enrollment.application.service;

import com.eduhub.enrollment.api.dto.request.MinimumExamScoreRequest;
import com.eduhub.enrollment.api.dto.response.CourseGradeScaleResponse;
import com.eduhub.enrollment.api.dto.response.MinimumExamScoreResponse;
import com.eduhub.enrollment.api.dto.response.MinimumExamScoreResponse.GradeThresholdResponse;
import com.eduhub.enrollment.domain.enums.MinimumExamScoreStatus;
import com.eduhub.enrollment.domain.policy.CourseGradePolicy;
import com.eduhub.enrollment.domain.policy.MinimumExamScorePolicy;
import com.eduhub.enrollment.domain.policy.ProcessScorePolicy;
import com.eduhub.enrollment.infrastructure.config.CourseGradeSettings;
import com.eduhub.shared.common.TextsNormalizer;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Tính thử trên đầu vào và cấu hình Enrollment, không truy vấn hoặc ghi điểm thật. Consumer kiểm tra danh tính. */
@Service
@RequiredArgsConstructor
public class MinimumExamScoreService {
    private final CourseGradeSettings settings;
    private final Clock clock;

    public MinimumExamScoreResponse solveMinimumExamScore(MinimumExamScoreRequest request) {
        var response = MinimumExamScoreResponse.builder().calculatedAt(LocalDateTime.now(clock));
        if (request == null) return clarification(response, "Hãy điền điểm TP1 và TP2.");
        String targetLetter = TextsNormalizer.normalizeKey(request.targetGradeLetter());
        response.componentScore1(request.componentScore1())
                .componentScore2(request.componentScore2())
                .targetGradeLetter(targetLetter.isEmpty() ? null : targetLetter);
        if (request.componentScore1() == null || request.componentScore2() == null)
            return clarification(response, "Hãy điền đủ điểm TP1 và TP2.");
        if (!ProcessScorePolicy.isValidComponentScore(request.componentScore1())
                || !ProcessScorePolicy.isValidComponentScore(request.componentScore2()))
            return clarification(
                    response, "TP1 và TP2 phải từ 0 đến 10, tối đa ba chữ số thập phân; 0 là điểm đã nhập.");
        var scale = CourseGradePolicy.requireValidScale(settings.getGradeScale());
        response.gradeScale(new CourseGradeScaleResponse(scale.stream()
                .map(band -> new CourseGradeScaleResponse.GradeBandResponse(
                        band.minimumScore(), band.letter(), band.gradePoint()))
                .toList()));
        if (targetLetter.isEmpty()) return solveGradeThresholds(request, scale, response);

        var target = scale.stream()
                .filter(band -> band.letter().equals(targetLetter))
                .findFirst()
                .orElse(null);
        if (target == null)
            return clarification(
                    response,
                    "Mức điểm mục tiêu không có trong thang hiện hành. Hãy chọn: "
                            + scale.stream()
                                    .map(CourseGradePolicy.GradeBand::letter)
                                    .collect(Collectors.joining(", ")) + ".");
        var calculation =
                MinimumExamScorePolicy.solve(request.componentScore1(), request.componentScore2(), targetLetter, scale);
        response.processScore(calculation.processScore())
                .targetMinimumScore10(target.minimumScore())
                .maximumCourseScore10(calculation.maximumGrade().score10())
                .maximumGradeLetter(calculation.maximumGrade().letter());
        if (!calculation.reachable())
            return response.status(MinimumExamScoreStatus.UNREACHABLE)
                    .message("Không thể đạt ngưỡng mục tiêu với TP1/TP2 đã nhập, kể cả điểm thi bằng 10.")
                    .build();
        return response.status(MinimumExamScoreStatus.SOLVED)
                .minimumExamScore(calculation.minimumExamScore())
                .minimumExamScoreTwoDecimals(calculation.minimumExamScoreTwoDecimals())
                .achievedCourseScore10(calculation.achievedGrade().score10())
                .achievedGradeLetter(calculation.achievedGrade().letter())
                .message(
                        "Đã tính và kiểm tra điểm thi tối thiểu theo bước 0,001. Đây là phép tính thử từ điểm bạn nhập.")
                .build();
    }

    private MinimumExamScoreResponse solveGradeThresholds(
            MinimumExamScoreRequest request,
            List<CourseGradePolicy.GradeBand> scale,
            MinimumExamScoreResponse.MinimumExamScoreResponseBuilder response) {
        // Cùng một phép tính cho từng ngưỡng để kết quả bảng và kết quả hỏi riêng có cùng cách làm tròn.
        var thresholds = scale.reversed().stream()
                .map(band -> {
                    var calculation = MinimumExamScorePolicy.solve(
                            request.componentScore1(), request.componentScore2(), band.letter(), scale);
                    return new GradeThresholdResponse(
                            band.letter(),
                            band.minimumScore(),
                            calculation.reachable(),
                            calculation.minimumExamScore(),
                            calculation.minimumExamScoreTwoDecimals());
                })
                .toList();
        var processScore =
                ProcessScorePolicy.calculateProcessScore(request.componentScore1(), request.componentScore2());
        var maximumGrade = CourseGradePolicy.calculateGrade(processScore, BigDecimal.TEN, scale);
        return response.status(MinimumExamScoreStatus.SOLVED)
                .processScore(processScore)
                .maximumCourseScore10(maximumGrade.score10())
                .maximumGradeLetter(maximumGrade.letter())
                .gradeThresholds(thresholds)
                .message("Điểm thi tối thiểu để đạt từng mức điểm chữ từ TP1 và TP2 đã nhập.")
                .build();
    }

    private MinimumExamScoreResponse clarification(
            MinimumExamScoreResponse.MinimumExamScoreResponseBuilder response, String message) {
        return response.status(MinimumExamScoreStatus.NEEDS_CLARIFICATION)
                .message(message)
                .build();
    }
}
