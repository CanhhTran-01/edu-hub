package com.eduhub.enrollment.api.dto.response;

import java.util.List;

public record LearningHistoryResponse(boolean historyComplete, List<LearningAttemptResponse> attempts) {}
