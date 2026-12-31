package bhoon.sugang_helper.seatalert.notification.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.seatalert.notification.dto.provider.NotificationTarget;
import bhoon.sugang_helper.seatalert.notification.exception.NotificationProviderException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class DiscordNotificationSenderTest {

    @ParameterizedTest
    @CsvSource({
            "120, invalid, 120",
            "120, '{\"retry_after\":1.5}', 120",
            "100, '{\"retry_after\":120.1}', 121",
            ", '{\"retry_after\":0.5}', 1",
            "invalid, '{\"retry_after\":-1}',"
    })
    @DisplayName("디스코드 요청 제한 시 헤더와 본문 중 더 긴 유효 대기 시간을 초 단위로 올림해 전달한다")
    void forwardsRateLimitDelay(String header, String body, Long expectedSeconds) {
        DiscordNotificationSender sender = new DiscordNotificationSender();
        RestClient.Builder builder = RestClient.builder().baseUrl("https://discord.example");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ReflectionTestUtils.setField(sender, "restClient", builder.build());
        ReflectionTestUtils.setField(sender, "botToken", "bot-token");
        var response = withStatus(HttpStatus.TOO_MANY_REQUESTS).contentType(MediaType.APPLICATION_JSON).body(body);
        if (header != null) {
            response.header(HttpHeaders.RETRY_AFTER, header);
        }
        server.expect(requestTo("https://discord.example/users/@me/channels")).andRespond(response);

        assertThatThrownBy(() -> sender.send(NotificationTarget.of("123"), "제목", "내용"))
                .isInstanceOfSatisfying(NotificationProviderException.class, failure -> {
                    assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.DISCORD_SEND_ERROR);
                    assertThat(failure.isRetryable()).isTrue();
                    assertThat(failure.getStatusCode()).isEqualTo(429);
                    assertThat(failure.getRetryAfterSeconds()).isEqualTo(expectedSeconds);
                });
        server.verify();
    }
}
