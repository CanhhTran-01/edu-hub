package com.eduhub.scheduling.api.dto.request;

import jakarta.validation.constraints.NotNull;
import java.time.DayOfWeek;
import java.time.LocalDate;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

@Data
public class WeeklyTimetableRequest {
    @NotNull(message = "Cần chọn ngày thứ Hai bắt đầu tuần")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate weekStartDate;

    public boolean hasSupportedWeekStartDate() {
        return weekStartDate != null
                && weekStartDate.getDayOfWeek() == DayOfWeek.MONDAY
                && weekStartDate.getYear() >= 1
                && weekStartDate.getYear() <= 9999;
    }
}
