package com.eduhub.people.api.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Data;

@Data
public class LecturerSearchRequest {
    private String keyword;
    private String lecturerCode;
    private String fullName;
    private String facultyCode;

    // Giữ cách cắt khoảng trắng theo String.trim() cho trạng thái giảng viên.
    @Pattern(regexp = "\\p{javaWhitespace}*|[\\x00-\\x20]*(?:ACTIVE|INACTIVE)[\\x00-\\x20]*")
    private String status;

    @PositiveOrZero
    private int page = 0;

    @Min(1)
    private int size = 20;
}
