package com.eduhub.enrollment.application.facade.impl;

import com.eduhub.enrollment.api.dto.response.CourseGradeScaleResponse;
import com.eduhub.enrollment.api.dto.response.CourseGradeScaleResponse.GradeBandResponse;
import com.eduhub.enrollment.application.facade.EnrollmentFacade;
import com.eduhub.enrollment.domain.policy.CourseGradePolicy;
import com.eduhub.enrollment.infrastructure.config.CourseGradeSettings;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Consumer chỉ nhận thang đã kiểm tra qua facade, không phụ thuộc settings hoặc policy nội bộ Enrollment. */
@Service
@RequiredArgsConstructor
public class EnrollmentGradeScaleFacadeImpl implements EnrollmentFacade.GradeScale {
    private final CourseGradeSettings settings;

    @Override
    public CourseGradeScaleResponse findCurrentGradeScale() {
        return new CourseGradeScaleResponse(CourseGradePolicy.requireValidScale(settings.getGradeScale()).stream()
                .map(band -> new GradeBandResponse(band.minimumScore(), band.letter(), band.gradePoint()))
                .toList());
    }
}
