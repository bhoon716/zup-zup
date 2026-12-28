package bhoon.sugang_helper.e2e;

import java.util.List;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;

@TestConfiguration
@Import(ModulithE2EFixtureController.class)
class ModulithE2EFixture {

    static final String PREFIX = "/oauth2/modulith-e2e";
    static final String COURSE_KEY = "modulith-e2e-course";
    static final String EMAIL = "module-e2e@example.invalid";
    static final String OTHER_EMAIL = "other-inbox@example.invalid";
    static final String INBOX_OCCURRED_AT = "2024-03-04T10:00:00";

    @Bean
    static BeanFactoryPostProcessor requireIsolatedResources(Environment environment) {
        return beanFactory -> {
            String url = environment.getRequiredProperty("spring.datasource.url");
            String redisHost = environment.getRequiredProperty("spring.data.redis.host");
            if (!url.startsWith("jdbc:h2:mem:modulith-e2e")
                    || !List.of("localhost", "127.0.0.1").contains(redisHost)) {
                throw new IllegalStateException("E2E requires in-memory H2 and loopback Redis");
            }
        };
    }
}
