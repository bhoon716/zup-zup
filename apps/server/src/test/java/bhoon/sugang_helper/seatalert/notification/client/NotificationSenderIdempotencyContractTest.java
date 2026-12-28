package bhoon.sugang_helper.seatalert.notification.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.common.util.EmailTemplateService;
import bhoon.sugang_helper.identity.user.service.UserDeviceService;
import bhoon.sugang_helper.seatalert.notification.dto.provider.NotificationTarget;
import bhoon.sugang_helper.seatalert.notification.exception.NotificationProviderException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import nl.martijndwars.webpush.Encoding;
import nl.martijndwars.webpush.Notification;
import nl.martijndwars.webpush.PushService;
import org.apache.http.HttpResponse;
import org.apache.http.StatusLine;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

@SuppressWarnings("PMD.AvoidDuplicateLiterals")
class NotificationSenderIdempotencyContractTest {

    private static final String IDEMPOTENCY_KEY = "c4Q4eVIRb9WX_qvYn9r1PQ";
    private static final String TITLE = "여석 발생";
    private static final String BODY = "빈자리가 생겼습니다.";

    @Test
    @DisplayName("봇 토큰이 없으면 디스코드 발송을 재시도하지 않는 실패로 처리한다")
    void rejectsMissingDiscordToken() {
        DiscordNotificationSender sender = new DiscordNotificationSender();

        assertThatThrownBy(() -> sender.sendDelivery(NotificationTarget.of("123"), "제목", "본문", "key", "/"))
                .isInstanceOfSatisfying(NotificationProviderException.class, failure -> {
                    assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.DISCORD_SEND_ERROR);
                    assertThat(failure.isRetryable()).isFalse();
                });
    }

    @Test
    @DisplayName("이메일은 안전한 사용자 정의 헤더로 발송 키를 전달한다")
    void emailCarriesTheDeliveryKeyInASafeCustomHeader() throws Exception {

        JavaMailSender mailSender = mock(JavaMailSender.class);
        EmailTemplateService templateService = mock(EmailTemplateService.class);
        EmailNotificationSender sender = new EmailNotificationSender(mailSender, templateService,
                "sender@example.com", "Sender");
        Method idempotentSend = idempotentSendMethod(sender);
        MimeMessage mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);
        when(templateService.loadTemplate(any(), any())).thenReturn("<p>notification</p>");

        invokeIdempotentSend(idempotentSend, sender, NotificationTarget.of("recipient@example.com"));


        assertThat(mimeMessage.getHeader("X-Idempotency-Key"))
                .containsExactly(IDEMPOTENCY_KEY);
    }

    @Test
    @DisplayName("웹 푸시는 Topic과 암호화된 본문에 같은 발송 키를 전달한다")
    @SuppressWarnings("deprecation")
    void webPushCarriesTheDeliveryKeyInBothTopicAndEncryptedPayload() throws Exception {

        WebPushNotificationSender sender = new WebPushNotificationSender("", "", "",
                new ObjectMapper(), mock(UserDeviceService.class));
        Method idempotentSend = idempotentSendMethod(sender);
        PushService pushService = mock(PushService.class);


        HttpResponse response = mock(HttpResponse.class);
        StatusLine statusLine = mock(StatusLine.class);
        ArgumentCaptor<Notification> notificationCaptor = ArgumentCaptor.forClass(Notification.class);
        when(pushService.sendAsync(notificationCaptor.capture(), eq(Encoding.AESGCM)))
                .thenReturn(CompletableFuture.completedFuture(response));
        when(response.getStatusLine()).thenReturn(statusLine);
        when(statusLine.getStatusCode()).thenReturn(201);
        sender.init();
        ReflectionTestUtils.setField(sender, "pushService", pushService);

        invokeIdempotentSend(idempotentSend, sender,
                NotificationTarget.ofWeb("https://fcm.googleapis.com/fcm/send/web-push-token",
                        generateP256dh(), generateAuth()));


        Notification sentNotification = notificationCaptor.getValue();
        JsonNode payload = new ObjectMapper().readTree(sentNotification.getPayload());
        assertThat(sentNotification.getTopic()).isEqualTo(IDEMPOTENCY_KEY);
        assertThat(payload.path("idempotencyKey").asText()).isEqualTo(IDEMPOTENCY_KEY);
    }

    @Test
    @DisplayName("Discord는 발송 키를 중복 방지 nonce로 강제한다")
    void discordUsesTheDeliveryKeyAsAnEnforcedNonce() throws Exception {

        DiscordNotificationSender sender = new DiscordNotificationSender();
        Method idempotentSend = idempotentSendMethod(sender);
        RestClient.Builder restClientBuilder = RestClient.builder().baseUrl("https://discord.com/api/v10");
        MockRestServiceServer server = MockRestServiceServer.bindTo(restClientBuilder).build();
        ReflectionTestUtils.setField(sender, "restClient", restClientBuilder.build());
        ReflectionTestUtils.setField(sender, "botToken", "bot-token");


        server.expect(requestTo("https://discord.com/api/v10/users/@me/channels"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bot bot-token"))
                .andRespond(withSuccess("{\"id\":\"dm-channel\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://discord.com/api/v10/channels/dm-channel/messages"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bot bot-token"))
                .andExpect(content().json("""
                        {"content":"**여석 발생**\\n\\n빈자리가 생겼습니다.",
                         "nonce":"c4Q4eVIRb9WX_qvYn9r1PQ",
                         "enforce_nonce":true}
                        """))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        invokeIdempotentSend(idempotentSend, sender, NotificationTarget.of("discord-user"));

        server.verify();
    }

    private static Method idempotentSendMethod(NotificationSender sender) {
        try {
            return sender.getClass().getMethod("send", NotificationTarget.class, String.class, String.class,
                    String.class);
        } catch (NoSuchMethodException exception) {
            throw new AssertionError("NotificationSender must expose send(target, title, message, idempotencyKey)",
                    exception);
        }
    }

    private static void invokeIdempotentSend(Method method, NotificationSender sender, NotificationTarget target)
            throws Exception {
        try {
            method.invoke(sender, target, TITLE, BODY, IDEMPOTENCY_KEY);
        } catch (InvocationTargetException exception) {
            throw new AssertionError("idempotent notification dispatch failed", exception.getCause());
        }
    }

    private static String generateP256dh() throws Exception {
        KeyPairGenerator keyPairGenerator = KeyPairGenerator.getInstance("EC");
        keyPairGenerator.initialize(new ECGenParameterSpec("secp256r1"));
        ECPublicKey publicKey = (ECPublicKey) keyPairGenerator.generateKeyPair().getPublic();
        byte[] encoded = new byte[65];
        encoded[0] = 4;
        copyCoordinate(publicKey.getW().getAffineX(), encoded, 1);
        copyCoordinate(publicKey.getW().getAffineY(), encoded, 33);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(encoded);
    }

    private static String generateAuth() {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[16]);
    }

    private static void copyCoordinate(BigInteger coordinate, byte[] target, int offset) {
        byte[] source = coordinate.toByteArray();
        int copiedLength = Math.min(source.length, 32);
        System.arraycopy(source, source.length - copiedLength, target, offset + 32 - copiedLength, copiedLength);
    }
}
