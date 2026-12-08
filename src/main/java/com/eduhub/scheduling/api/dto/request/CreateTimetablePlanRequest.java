package com.eduhub.scheduling.api.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import lombok.Data;

@Data
public class CreateTimetablePlanRequest {
    @NotNull(message = "Danh sách lớp giữ cố định không được null")
    private List<@NotNull @Positive Long> pinnedModuleClassIds = List.of();

    // Bỏ field thì BE lấy gợi ý ở lần đầu; gửi danh sách để chỉ định số lớp dự kiến theo môn.
    private List<@NotNull @Valid AdditionalSubject> additionalSubjects;

    public record AdditionalSubject(
            @NotNull @Positive Long subjectId, @NotNull @Positive Integer additionalClassCount) {}
}
