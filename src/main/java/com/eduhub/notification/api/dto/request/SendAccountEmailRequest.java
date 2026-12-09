package com.eduhub.notification.api.dto.request;

import com.eduhub.notification.domain.enums.EmailTemplateType;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import lombok.Builder;

/** Mật khẩu chỉ truyền trong bộ nhớ để gửi, không lưu vào bảng thông báo hoặc ghi log. */
@Builder
public record SendAccountEmailRequest(
        String recipient,
        String username,
        @NotBlank(message = "Cần mật khẩu tạm thời để gửi email tài khoản.") String temporaryPassword,
        EmailTemplateType templateType) {

    @AssertTrue(message = "Chọn mẫu cấp tài khoản hoặc đặt lại mật khẩu. Mẫu cấp tài khoản cần tên đăng nhập.")
    @JsonIgnore
    public boolean isAccountTemplateSelectionValid() {
        return templateType == EmailTemplateType.PASSWORD_RESET
                || (templateType == EmailTemplateType.ACCOUNT_CREATED && username != null && !username.isBlank());
    }
}
