package com.eduhub.enrollment.api.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SearchCourseGradesRequest {
    private String keyword;

    @Positive(message = "ID phải là số nguyên dương")
    private Long semesterId;

    @Positive(message = "ID phải là số nguyên dương")
    private Long subjectId;

    @Positive(message = "ID phải là số nguyên dương")
    private Long moduleClassId;

    @Min(value = 0, message = "page phải không âm")
    private int page = 0;

    @Min(value = 1, message = "size phải từ 1 đến 100")
    @Max(value = 100, message = "size phải từ 1 đến 100")
    private int size = 20;
}
