package bhoon.sugang_helper.seatalert.notification.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import bhoon.sugang_helper.common.util.EmailTemplateService;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.seatalert.notification.exception.NotificationProviderException;
import bhoon.sugang_helper.seatalert.api.NotificationChannel;
import bhoon.sugang_helper.seatalert.notification.dto.provider.NotificationTarget;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.javamail.JavaMailSender;

@ExtendWith(MockitoExtension.class)
class EmailNotificationSenderTest {

    private static final String RECIPIENT_EMAIL = "recipient@example.com";
    private static final String HTML_CONTENT = "<html>HTML Content</html>";
    private static final String TEMPLATE_NAME = "notification";

    private EmailNotificationSender emailNotificationSender;

    @Mock
    private JavaMailSender mailSender;

    @Mock
    private EmailTemplateService templateService;

    @BeforeEach
    void setUp() {
        emailNotificationSender = new EmailNotificationSender(mailSender, templateService, "test@example.com",
                "TestSender");
    }

    @Test
    @DisplayName("이메일 발송 성공")
    void send_success() {

        String to = RECIPIENT_EMAIL;
        String title = "제목";
        String content = "내용";
        given(mailSender.createMimeMessage()).willReturn(mock(MimeMessage.class));
        given(templateService.loadTemplate(eq(TEMPLATE_NAME), anyMap())).willReturn(HTML_CONTENT);


        emailNotificationSender.send(NotificationTarget.of(to), title, content);


        verify(mailSender, times(1)).send(any(MimeMessage.class));
        verify(templateService).loadTemplate(eq(TEMPLATE_NAME), argThat(values ->
                values.get("seatAlertLink").isEmpty()));
    }

    @Test
    @DisplayName("빈자리 이메일에만 알림함 링크를 넣고 본문은 이스케이프한다")
    void includesSeatAlertLink() {
        given(mailSender.createMimeMessage()).willReturn(mock(MimeMessage.class));
        given(templateService.loadTemplate(eq(TEMPLATE_NAME), anyMap())).willReturn(HTML_CONTENT);

        emailNotificationSender.sendDelivery(NotificationTarget.of(RECIPIENT_EMAIL),
                "제목", "<내용>", "key", "/notifications?seat_alert=email");

        verify(templateService).loadTemplate(eq(TEMPLATE_NAME), argThat(values ->
                values.get("seatAlertLink").contains("href=\"https://www.zup-zup.com/notifications?seat_alert=email\"")
                        && values.get("message").equals("&lt;내용&gt;")));
    }

    @Test
    @DisplayName("이메일 채널 지원 여부 확인")
    void supports_email_channel() {

        assertThat(emailNotificationSender.supports(NotificationChannel.EMAIL)).isTrue();
        assertThat(emailNotificationSender.supports(NotificationChannel.WEB)).isFalse();
    }

    @Test
    @DisplayName("SMTP 인증 실패는 자격 증명 없이 제공자 오류로 전달하고 재시도는 유지한다")
    void authenticationFailurePreservesRetryabilityAndHidesCredentials() {

        given(mailSender.createMimeMessage()).willReturn(mock(MimeMessage.class));
        given(templateService.loadTemplate(eq(TEMPLATE_NAME), anyMap())).willReturn(HTML_CONTENT);
        Mockito.doThrow(new MailAuthenticationException("private-credential"))
                .when(mailSender).send(any(MimeMessage.class));


        assertThatThrownBy(() -> emailNotificationSender.send(NotificationTarget.of(RECIPIENT_EMAIL), "제목", "내용"))
                .isInstanceOfSatisfying(NotificationProviderException.class, failure -> {
                    assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.EMAIL_SEND_ERROR);
                    assertThat(failure.isRetryable()).isTrue();
                    assertThat(failure.getReason()).isEqualTo("SMTP_AUTHENTICATION_FAILED");
                    assertThat(failure.getCause()).isNull();
                    assertThat(failure.getMessage()).doesNotContain("private-credential");
                });
    }

    @Test
    @DisplayName("이메일 발송 실패 로그와 예외에 수신자 원문을 남기지 않는다")
    void send_failureDoesNotLogOrExposeRecipient() {

        String recipient = RECIPIENT_EMAIL;
        given(mailSender.createMimeMessage()).willReturn(mock(MimeMessage.class));
        given(templateService.loadTemplate(eq(TEMPLATE_NAME), anyMap())).willReturn(HTML_CONTENT);
        Mockito.doThrow(new RuntimeException("provider rejected " + recipient))
                .when(mailSender).send(any(MimeMessage.class));
        Logger logger = (Logger) LoggerFactory.getLogger(EmailNotificationSender.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        Level previousLevel = logger.getLevel();
        logger.setLevel(Level.DEBUG);
        appender.start();
        logger.addAppender(appender);


        try {
            assertThatThrownBy(() -> emailNotificationSender.send(NotificationTarget.of(recipient), "제목", "내용"))
                    .hasMessageNotContaining(recipient);
            assertThat(appender.list).singleElement().satisfies(event -> {
                assertThat(event.getFormattedMessage()).doesNotContain(recipient, "@example.com", "provider rejected");
                assertThat(event.getKeyValuePairs().toString()).doesNotContain(recipient, "@example.com", "provider rejected");
                assertThat(event.getKeyValuePairs()).extracting(pair -> pair.key, pair -> pair.value)
                        .contains(tuple("event", "email_notification_failed"), tuple("failureCode", "N001"),
                                tuple("exceptionType", "RuntimeException"));
                assertThat(event.getKeyValuePairs()).anySatisfy(pair -> {
                    assertThat(pair.key).isEqualTo("recipientFingerprint");
                    assertThat(pair.value).asString().startsWith("sha256:");
                });
            });
        } finally {
            logger.detachAppender(appender);
            appender.stop();
            logger.setLevel(previousLevel);
        }
    }
}
