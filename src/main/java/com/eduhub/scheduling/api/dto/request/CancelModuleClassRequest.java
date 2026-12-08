package com.eduhub.scheduling.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class CancelModuleClassRequest {
    @NotBlank(message = "Lý do hủy lớp không được để trống")
    private String reason;
}
