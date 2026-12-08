package com.eduhub.curriculum.api.dto.response;

import lombok.*;

@Data
@Builder
public class CurriculumOpeningSubjectResponse {
    private String curriculumCode;
    private Long subjectId;
    private String subjectCode;
    private String subjectName;
    private int credits;
    private int recommendSemester;
}
