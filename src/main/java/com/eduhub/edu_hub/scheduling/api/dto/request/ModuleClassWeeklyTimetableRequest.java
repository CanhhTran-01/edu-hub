package com.eduhub.edu_hub.scheduling.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** Tra lịch tuần của một lớp theo mã nghiệp vụ trong kỳ đã chọn. */
@Data
@EqualsAndHashCode(callSuper = true)
public class ModuleClassWeeklyTimetableRequest extends WeeklyTimetableRequest {
    @NotBlank(message = "Cần nhập mã lớp học phần")
    private String moduleClassCode;
}
