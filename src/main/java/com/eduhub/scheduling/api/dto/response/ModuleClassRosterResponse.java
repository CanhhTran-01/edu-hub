package com.eduhub.scheduling.api.dto.response;

import com.eduhub.enrollment.api.dto.response.ModuleClassStudentResponse;
import java.util.List;

public record ModuleClassRosterResponse(ModuleClassResponse moduleClass, List<ModuleClassStudentResponse> students) {}
