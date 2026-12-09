package com.eduhub.people.api.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Data;

@Data
public class StudentSearchRequest {
    private String keyword; // MSSV hoặc họ tên
    private Long majorId;
    private Long cohortId;
    private Long classId;

    @Pattern(regexp = "\\p{javaWhitespace}*|STUDYING|DEACTIVATED|DELETED")
    private String activityStatus;

    @PositiveOrZero
    private int page = 0;

    @Min(1)
    private int size = 20;
}
