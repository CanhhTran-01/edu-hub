package com.eduhub.edu_hub.people.api.dto.request;

import lombok.Data;

@Data
public class LecturerSearchRequest {
    private String keyword;
    private String lecturerCode;
    private String fullName;
    private String facultyCode;
    private String status;
    private int page = 0;
    private int size = 20;
}
