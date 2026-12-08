package com.eduhub.people.api.dto.response;

import com.eduhub.people.domain.enums.LecturerStatus;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class LecturerSimpleResponse {
    private Long id;
    private String lecturerCode;
    private String fullName;
    private String email;
    private String phone;
    private String facultyName;
    private LecturerStatus status;
}
