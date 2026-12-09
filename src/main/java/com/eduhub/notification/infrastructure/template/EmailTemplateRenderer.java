package com.eduhub.notification.infrastructure.template;

import static com.eduhub.shared.systemconfig.domain.enums.SystemConfigKey.*;

import com.eduhub.notification.api.dto.request.SendAccountEmailRequest;
import com.eduhub.notification.api.dto.request.SendAdmissionConfirmationEmailRequest;
import com.eduhub.notification.domain.enums.EmailTemplateType;
import com.eduhub.shared.systemconfig.api.dto.response.SystemConfigSnapshotResponse;
import com.eduhub.shared.systemconfig.application.service.SystemConfigService;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

@Component
public class EmailTemplateRenderer {
    private final TemplateEngine templateEngine;
    private final SystemConfigService systemConfigService;

    public EmailTemplateRenderer(
            @Qualifier("notificationEmailTemplateEngine") TemplateEngine templateEngine,
            SystemConfigService systemConfigService) {
        this.templateEngine = templateEngine;
        this.systemConfigService = systemConfigService;
    }

    /** Dựng email tài khoản từ request đã được facade kiểm tra. */
    public RenderedEmail renderAccountEmail(SendAccountEmailRequest request) {
        return renderEmailTemplate(request.templateType(), request.username(), request.temporaryPassword());
    }

    public RenderedEmail renderAdmissionConfirmationEmail(SendAdmissionConfirmationEmailRequest request) {
        return renderEmailTemplate(EmailTemplateType.ADMISSION_CONFIRMED, request.username(), null);
    }

    private RenderedEmail renderEmailTemplate(
            EmailTemplateType templateType, String username, String temporaryPassword) {
        EmailTemplateDefinition templateDefinition = resolveTemplateDefinition(templateType);
        var mailConfiguration = systemConfigService.getSnapshot();
        Context templateContext = createTemplateContext(username, temporaryPassword, mailConfiguration);

        // TODO(NOTIFICATION_SERVICE): Thống nhất quyền sở hữu template và templateCode/data khi tích hợp dịch vụ ngoài.

        return RenderedEmail.builder()
                .subject(mailConfiguration.getString(MAIL_BRAND_NAME) + " - " + templateDefinition.subjectTitle())
                .htmlBody(
                        templateEngine.process("email/" + templateDefinition.templateName() + ".html", templateContext))
                .textBody(templateEngine.process(
                        "email-text/" + templateDefinition.templateName() + ".txt", templateContext))
                .build();
    }

    private EmailTemplateDefinition resolveTemplateDefinition(EmailTemplateType templateType) {
        return switch (templateType) {
            case ACCOUNT_CREATED -> new EmailTemplateDefinition("account-created", "Thông tin tài khoản");
            case PASSWORD_RESET -> new EmailTemplateDefinition("password-reset", "Mật khẩu tạm thời");
            case ADMISSION_CONFIRMED -> new EmailTemplateDefinition("admission-confirmed", "Xác nhận nhập học");
        };
    }

    private Context createTemplateContext(
            String username, String temporaryPassword, SystemConfigSnapshotResponse mailConfiguration) {
        Context templateContext = new Context(Locale.forLanguageTag("vi-VN"));
        templateContext.setVariable("brandName", mailConfiguration.getString(MAIL_BRAND_NAME));
        templateContext.setVariable("loginUrl", trimToNull(mailConfiguration.getString(MAIL_LOGIN_URL)));
        templateContext.setVariable("supportEmail", trimToNull(mailConfiguration.getString(MAIL_SUPPORT_EMAIL)));
        templateContext.setVariable("username", trimToNull(username));
        templateContext.setVariable("temporaryPassword", temporaryPassword);
        return templateContext;
    }

    private String trimToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    private record EmailTemplateDefinition(String templateName, String subjectTitle) {}
}
