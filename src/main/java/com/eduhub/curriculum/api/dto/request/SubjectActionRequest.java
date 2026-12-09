package com.eduhub.curriculum.api.dto.request;

import jakarta.validation.GroupSequence;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
@GroupSequence({SubjectActionRequest.class, SubjectActionRequest.Confirmation.class})
public class SubjectActionRequest {
    public static final String CONFIRMED_FIELD = "confirmed";

    // Lý do sai giữ lỗi validation theo trường trước khi xét mã lỗi xác nhận thao tác.
    interface Confirmation {}

    @NotBlank(message = "Lý do không được để trống")
    private String reason;

    // cờ xác nhận thao tác từ client gửi về
    @AssertTrue(groups = Confirmation.class, message = "Cần xác nhận thao tác trước khi thực hiện")
    private boolean confirmed;
}
