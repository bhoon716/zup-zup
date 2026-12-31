package bhoon.sugang_helper.seatalert.notification.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class RetryAfterTest {

    @Test
    @DisplayName("HTTP 날짜까지 남은 시간을 초 단위로 올림하고 지난 날짜는 0으로 처리한다")
    void roundsUpRemainingSeconds() {
        Instant now = Instant.parse("2026-01-01T00:00:00.900Z");

        Long future = RetryAfter.parseSeconds("Thu, 01 Jan 2026 00:01:00 GMT", now);
        Long past = RetryAfter.parseSeconds("Wed, 31 Dec 2025 23:59:59 GMT", now);

        assertThat(future).isEqualTo(60L);
        assertThat(past).isZero();
    }

    @Test
    @DisplayName("초 단위 값이 정수 범위를 넘으면 표현 가능한 최대 대기 시간을 전달한다")
    void preservesVeryLongDelays() {
        assertThat(RetryAfter.parseSeconds("9223372036854775808")).isEqualTo(Long.MAX_VALUE);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "-1", "0.5", "invalid"})
    @DisplayName("누락되거나 해석할 수 없는 Retry-After는 무시한다")
    void ignoresInvalidHeaders(String header) {
        assertThat(RetryAfter.parseSeconds(header)).isNull();
    }
}
