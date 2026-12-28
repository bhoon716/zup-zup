package bhoon.sugang_helper.common.config;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

public final class TestContainerFixtures {

    private static final int REDIS_PORT = 6379;

    private TestContainerFixtures() {
    }

    public static MySQLContainer<?> mysql() {
        return new MySQLContainer<>("mysql:8.4");
    }

    public static GenericContainer<?> redis() {
        return new GenericContainer<>(DockerImageName.parse("redis:6-alpine")).withExposedPorts(REDIS_PORT);
    }

    public static void registerMySql(DynamicPropertyRegistry properties, MySQLContainer<?> mysql) {
        properties.add("spring.datasource.url", mysql::getJdbcUrl);
        properties.add("spring.datasource.username", mysql::getUsername);
        properties.add("spring.datasource.password", mysql::getPassword);
        properties.add("spring.datasource.driver-class-name", mysql::getDriverClassName);
    }

    public static void registerRedis(DynamicPropertyRegistry properties, GenericContainer<?> redis) {
        properties.add("spring.data.redis.host", redis::getHost);
        properties.add("spring.data.redis.port", () -> redis.getMappedPort(REDIS_PORT));
    }
}
