package com.eduhub.enrollment.api.dto.response;

import com.eduhub.enrollment.domain.enums.MinimumExamScoreStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Builder;

/** Giữ đầu vào, thang và kết quả đã xác minh để mở lại hoặc tiếp tục tính trong hội thoại. */
@Builder
public record MinimumExamScoreResponse(
        MinimumExamScoreStatus status,
        String subjectName,
        BigDecimal componentScore1,
        BigDecimal componentScore2,
        BigDecimal processScore,
        String targetGradeLetter,
        BigDecimal targetMinimumScore10,
        BigDecimal minimumExamScore,
        BigDecimal minimumExamScoreTwoDecimals,
        BigDecimal achievedCourseScore10,
        String achievedGradeLetter,
        BigDecimal maximumCourseScore10,
        String maximumGradeLetter,
        CourseGradeScaleResponse gradeScale,
        List<GradeThresholdResponse> gradeThresholds,
        LocalDateTime calculatedAt,
        String message) {

    /** Mốc điểm thi để đạt ít nhất ngưỡng điểm chữ tương ứng. */
    public record GradeThresholdResponse(
            String targetGradeLetter,
            BigDecimal targetMinimumScore10,
            boolean reachable,
            BigDecimal minimumExamScore,
            BigDecimal minimumExamScoreTwoDecimals) {}
}
