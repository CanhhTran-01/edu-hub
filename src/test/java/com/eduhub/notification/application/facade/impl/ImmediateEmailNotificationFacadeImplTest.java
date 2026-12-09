package com.eduhub.notification.application.facade.impl;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.eduhub.notification.api.dto.request.SendAccountEmailRequest;
import com.eduhub.notification.api.dto.request.SendAdmissionConfirmationEmailRequest;
import com.eduhub.notification.domain.enums.EmailTemplateType;
import com.eduhub.notification.infrastructure.mail.SmtpEmailSender;
import com.eduhub.notification.infrastructure.template.EmailTemplateRenderer;
import com.eduhub.notification.infrastructure.template.RenderedEmail;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.springframework.mail.MailSendException;

class ImmediateEmailNotificationFacadeImplTest {
    private static final ValidatorFactory VALIDATOR_FACTORY = Validation.buildDefaultValidatorFactory();
    private static final String RECIPIENT_EMAIL = "student@example.com";

    private final SmtpEmailSender mail = mock(SmtpEmailSender.class);
    private final EmailTemplateRenderer templates = mock(EmailTemplateRenderer.class);
    private final ImmediateEmailNotificationFacadeImpl facade =
            new ImmediateEmailNotificationFacadeImpl(mail, templates, VALIDATOR_FACTORY.getValidator());
    private final RenderedEmail accountEmail = RenderedEmail.builder()
            .subject("Thông tin tài khoản")
            .textBody("Thông tin tài khoản")
            .htmlBody("<p>Thông tin tài khoản</p>")
            .build();
    private final RenderedEmail admissionEmail = RenderedEmail.builder()
            .subject("Xác nhận nhập học")
            .textBody("Dùng mật khẩu hiện tại")
            .htmlBody("<p>Dùng mật khẩu hiện tại</p>")
            .build();

    @AfterAll
    static void closeValidatorFactory() {
        VALIDATOR_FACTORY.close();
    }

    @BeforeEach
    void renderedContent() {
        when(templates.renderAccountEmail(any())).thenReturn(accountEmail);
        when(templates.renderAdmissionConfirmationEmail(any())).thenReturn(admissionEmail);
    }

    @Test
    void reportsAccountDeliveryWithoutExposingTransportDetails() {
        var result = facade.sendAccountEmail(SendAccountEmailRequest.builder()
                .recipient("student@example.com")
                .username("CNTT080101")
                .temporaryPassword("12345")
                .templateType(EmailTemplateType.ACCOUNT_CREATED)
                .build());
        assertThat(result.sent()).isTrue();
        assertThat(result.error()).isNull();
        verify(mail).sendEmail("student@example.com", accountEmail);
    }

    @Test
    void returnsFailureInsteadOfInterruptingAccountCreation() {
        doThrow(new MailSendException("SMTP unavailable")).when(mail).sendEmail("student@example.com", accountEmail);
        var result = facade.sendAccountEmail(SendAccountEmailRequest.builder()
                .recipient("student@example.com")
                .temporaryPassword("temporary")
                .templateType(EmailTemplateType.PASSWORD_RESET)
                .build());
        assertThat(result.sent()).isFalse();
        assertThat(result.error()).isEqualTo("EMAIL_SEND_FAILED");
    }

    @Test
    void reEnrollmentUsesConfirmationWithoutInitialPassword() {
        var result = facade.sendAdmissionConfirmationEmail(SendAdmissionConfirmationEmailRequest.builder()
                .recipient("student@example.com")
                .username("CNTT080101")
                .build());
        assertThat(result.sent()).isTrue();
        verify(mail).sendEmail("student@example.com", admissionEmail);
        verifyNoMoreInteractions(mail);
    }

    @Test
    void renderFailureReturnsASeparateErrorWithoutCallingSmtp() {
        when(templates.renderAccountEmail(any())).thenThrow(new IllegalStateException("Template unavailable"));
        var result = facade.sendAccountEmail(SendAccountEmailRequest.builder()
                .recipient("student@example.com")
                .username("CNTT080101")
                .temporaryPassword("12345")
                .templateType(EmailTemplateType.ACCOUNT_CREATED)
                .build());
        assertThat(result.sent()).isFalse();
        assertThat(result.error()).isEqualTo("EMAIL_TEMPLATE_RENDER_FAILED");
        verifyNoInteractions(mail);
    }

    @ParameterizedTest(name = "[{index}] từ chối request email tài khoản không hợp lệ")
    @NullSource
    @MethodSource("invalidAccountEmailRequests")
    void rejectsInvalidAccountEmailBeforeRenderingOrSending(SendAccountEmailRequest request) {
        var delivery = facade.sendAccountEmail(request);

        assertThat(delivery.sent()).isFalse();
        assertThat(delivery.error()).isEqualTo("EMAIL_TEMPLATE_RENDER_FAILED");
        verifyNoInteractions(templates, mail);
    }

    private static Stream<SendAccountEmailRequest> invalidAccountEmailRequests() {
        return Stream.of(
                new SendAccountEmailRequest(RECIPIENT_EMAIL, "CNTT080101", "temporary", null),
                new SendAccountEmailRequest(
                        RECIPIENT_EMAIL, "CNTT080101", "temporary", EmailTemplateType.ADMISSION_CONFIRMED),
                new SendAccountEmailRequest(RECIPIENT_EMAIL, null, "temporary", EmailTemplateType.ACCOUNT_CREATED),
                new SendAccountEmailRequest(RECIPIENT_EMAIL, "\u2003", "temporary", EmailTemplateType.ACCOUNT_CREATED),
                new SendAccountEmailRequest(RECIPIENT_EMAIL, null, null, EmailTemplateType.PASSWORD_RESET),
                new SendAccountEmailRequest(RECIPIENT_EMAIL, null, "\u2003", EmailTemplateType.PASSWORD_RESET));
    }
}
