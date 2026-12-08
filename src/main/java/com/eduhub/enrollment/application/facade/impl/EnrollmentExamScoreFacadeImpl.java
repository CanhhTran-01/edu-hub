package com.eduhub.enrollment.application.facade.impl;

import com.eduhub.enrollment.api.dto.request.MinimumExamScoreRequest;
import com.eduhub.enrollment.api.dto.response.MinimumExamScoreResponse;
import com.eduhub.enrollment.application.facade.EnrollmentFacade;
import com.eduhub.enrollment.application.service.MinimumExamScoreService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class EnrollmentExamScoreFacadeImpl implements EnrollmentFacade.ExamScore {
    private final MinimumExamScoreService examScoreService;

    @Override
    public MinimumExamScoreResponse solveMinimumExamScore(MinimumExamScoreRequest request) {
        return examScoreService.solveMinimumExamScore(request);
    }
}
