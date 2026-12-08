package com.eduhub.scheduling.api.mapper;

import com.eduhub.scheduling.api.dto.response.OpeningSubjectResponse;
import com.eduhub.scheduling.domain.model.AcademicPlanningSnapshot;
import com.eduhub.scheduling.domain.policy.OpeningDemandPolicy.SubjectDemand;
import lombok.NoArgsConstructor;

@NoArgsConstructor
public final class OpeningSubjectResponseMapper {

    public static OpeningSubjectResponse toResponse(SubjectDemand demand, AcademicPlanningSnapshot planningSnapshot) {
        var subject = demand.subject();
        return OpeningSubjectResponse.builder()
                .subjectId(subject.subjectId())
                .subjectCode(subject.subjectCode())
                .subjectName(subject.subjectName())
                .credits(subject.credits())
                .onTimeStudentCount(demand.onTimeStudentCount())
                .retakeStudentCount(demand.retakeStudentCount())
                .missedStudentCount(demand.missedStudentCount())
                .expectedStudentCount(demand.expectedStudentCount())
                .recommendedClassCount(demand.recommendedClassCount())
                .dataSource(planningSnapshot.source())
                .historyComplete(planningSnapshot.historyComplete())
                .firstSupportedAdmissionYear(planningSnapshot.firstSupportedAdmissionYear())
                .excludedStudentCount(planningSnapshot.excludedStudentCount())
                .scopeNotice(planningSnapshot.scopeNotice())
                .build();
    }
}
