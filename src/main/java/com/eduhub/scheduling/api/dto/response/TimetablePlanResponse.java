package com.eduhub.scheduling.api.dto.response;

import com.eduhub.scheduling.domain.enums.TimetablePlanState;
import java.time.LocalDateTime;
import java.util.List;

public record TimetablePlanResponse(
        Long id,
        Long semesterId,
        long revision,
        TimetablePlanState state,
        Long hardPenalty,
        Long softPenalty,
        List<String> violations,
        TimetableAllocationResponse allocation,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        List<Long> moduleClassIdsToSchedule,
        boolean canApply,
        List<DraftModuleClassResponse> draftModuleClasses) {

    public record DraftModuleClassResponse(
            Long draftClassId, String moduleClassCode, Long subjectId, String subjectCode, int maxCapacity) {}
}
