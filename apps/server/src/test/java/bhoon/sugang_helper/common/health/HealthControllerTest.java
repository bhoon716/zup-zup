package bhoon.sugang_helper.common.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import bhoon.sugang_helper.common.dto.response.HealthCheckResponse;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.boot.info.BuildProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class HealthControllerTest {

    private static final Instant BUILD_TIME = Instant.parse("2026-01-25T01:00:00Z");
    private static final String READINESS_GROUP = "readiness";

    private HealthEndpoint healthEndpoint;
    private HealthController healthController;

    @BeforeEach
    void setUp() {
        BuildProperties buildProperties = mock(BuildProperties.class);
        healthEndpoint = mock(HealthEndpoint.class);
        healthController = new HealthController(buildProperties, healthEndpoint);

        given(buildProperties.getVersion()).willReturn("test-version");
        given(buildProperties.getTime()).willReturn(BUILD_TIME);
    }

    @Test
    @DisplayName("준비 상태가 정상이면 외부 상태 확인은 성공한다")
    void externalHealthReturnsOkWhenReadinessIsUp() {

        given(healthEndpoint.healthForPath(READINESS_GROUP)).willReturn(Health.up().build());

        ResponseEntity<HealthCheckResponse> response = healthController.checkHealth();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo("UP");
        assertThat(response.getBody().version()).isEqualTo("test-version");
    }

    @Test
    @DisplayName("준비 상태가 실패하면 외부 상태 확인은 서비스 불가를 반환한다")
    void externalHealthReturnsServiceUnavailableWhenReadinessIsDown() {
        given(healthEndpoint.healthForPath(READINESS_GROUP)).willReturn(Health.down().build());

        ResponseEntity<HealthCheckResponse> response = healthController.checkHealth();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo("DOWN");
        assertThat(response.getBody().version()).isEqualTo("test-version");
    }
}
