package com.eduhub.edu_hub.people.api.dto.response;

import com.eduhub.edu_hub.curriculum.api.dto.response.SubjectSimpleResponse;
import com.eduhub.edu_hub.people.domain.enums.LecturerStatus;
import java.util.List;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class LecturerDetailResponse {
    private Long id;
    private String lecturerCode;
    private String fullName;
    private String email;
    private String phone;
    private java.time.LocalDate dateOfBirth;
    private String citizenId;
    private String facultyCode;
    private String facultyName;
    private LecturerStatus status;
    private Integer recruitmentYear;

    @Builder.Default
    private List<SubjectSimpleResponse> teachingSubjects = List.of();
}
