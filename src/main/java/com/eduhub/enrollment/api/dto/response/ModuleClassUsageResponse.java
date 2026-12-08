package com.eduhub.enrollment.api.dto.response;

public record ModuleClassUsageResponse(
        boolean historyComplete, long enrollmentCount, long studentCount, String dataSource) {}
