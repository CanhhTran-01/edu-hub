package com.eduhub.enrollment.api.dto.response;

import com.eduhub.scheduling.api.dto.response.ClassScheduleResponse;
import java.util.List;

public record StudentRegistrationScheduleOptionsResponse(
        Long semesterId,
        Integer minimumCredits,
        Integer maximumCredits,
        List<ScheduleOptionSubjectResponse> neededSubjects,
        List<ScheduleOptionSubjectResponse> advanceSubjects) {

    public record ScheduleOptionSubjectResponse(
            Long subjectId,
            String subjectCode,
            String subjectName,
            int credits,
            List<ScheduleOptionClassResponse> classes) {}

    public record ScheduleOptionClassResponse(
            Long moduleClassId, String moduleClassCode, int remainingSeats, List<ClassScheduleResponse> schedules) {}
}
