package bhoon.sugang_helper.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;

class ProductionConfigTemplateTest {

    @Test
    @DisplayName("운영 앱은 자체 마이그레이션과 개발 콘솔을 끄고 관리 접근을 제한한다")
    void restrictsProductionAccess() throws IOException {
        var config = new YamlPropertySourceLoader()
                .load("production", new ClassPathResource("application-prod.yml")).getFirst();

        assertThat(config.getProperty("spring.flyway.enabled")).isEqualTo(false);
        assertThat(config.getProperty("spring.h2.console.enabled")).isEqualTo(false);
        assertThat(config.getProperty("server.servlet.session.cookie.secure")).isEqualTo(true);
        assertThat(config.getProperty("management.endpoints.access.default")).isEqualTo("none");
        assertThat(config.getProperty("management.endpoints.web.exposure.include")).isEqualTo("health, prometheus");
    }
}
