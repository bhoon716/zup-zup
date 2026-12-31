package bhoon.sugang_helper.seatalert.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import bhoon.sugang_helper.common.api.notifications.NotificationProperties;
import bhoon.sugang_helper.common.config.TestContainerFixtures;
import bhoon.sugang_helper.identity.user.repository.UserRepository;
import bhoon.sugang_helper.identity.user.service.UserNotificationQueryService;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationOutboxRepository;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationDeliveryRepository;
import bhoon.sugang_helper.seatalert.notification.enums.SeatNotificationDeliveryStatus;
import bhoon.sugang_helper.seatalert.notification.enums.SeatNotificationOutboxStatus;
import java.time.LocalDateTime;
import bhoon.sugang_helper.seatalert.subscription.repository.SubscriptionRepository;
import bhoon.sugang_helper.seatalert.subscription.service.SubscriptionQueryService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Tag("migration")
@Testcontainers
@DataJpaTest(showSql = false, properties = {
    "spring.autoconfigure.exclude=",
    "spring.flyway.enabled=true",
    "spring.jpa.hibernate.ddl-auto=validate"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ContextConfiguration(classes = SeatNotificationOutboxMaterializationMySqlTest.Config.class)
@MockitoBean(types = {NotificationService.class, InboxWebPushNotices.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SeatNotificationOutboxMaterializationMySqlTest {

    @Container
    static final MySQLContainer<?> MYSQL = TestContainerFixtures.mysql();

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private SeatNotificationOutboxProcessor processor;

    @Autowired
    private SeatNotificationDeliveryRepository deliveryRepository;

    @Autowired
    private SeatNotificationOutboxRepository outboxRepository;

    @DynamicPropertySource
    static void dataSource(DynamicPropertyRegistry properties) {
        TestContainerFixtures.registerMySql(properties, MYSQL);
    }

    @Test
    @DisplayName("기존 작업과 비활성 채널을 건너뛰고 같은 이벤트 재처리에서도 작업을 한 번만 생성한다")
    void preservesExistingDeliveriesAndChannelPolicy() {

        Long outboxId = seedOutboxAndSubscribers();
        assertThat(outboxRepository.findPendingBacklog(SeatNotificationOutboxStatus.PENDING).getDepth()).isEqualTo(1);
        assertThat(outboxRepository.findPendingBacklog(SeatNotificationOutboxStatus.PENDING).getOldestPendingAt()).isNotNull();
        jdbc.update("""
                insert into seat_notification_deliveries (outbox_id, user_id, channel, status, attempts,
                    next_attempt_at, idempotency_key)
                values (?, 1, 'EMAIL', 'SENT', 1, now(), uuid())
                """, outboxId);
        jdbc.update("""
                insert into user_devices (user_id, token, p256dh, auth)
                values (1, 'third-endpoint', 'test-public-key', 'test-auth')
                """);
        List<Map<String, Object>> existingDelivery = findDeliveries(outboxId);
        assertThat(existingDelivery).hasSize(1);

        processor.materializePendingOutboxes();
        List<Map<String, Object>> materializedDeliveries = findDeliveries(outboxId);
        assertThat(materializedDeliveries).hasSize(6).containsAll(existingDelivery);
        jdbc.update("update seat_inbox_items set read_at = now() where outbox_id = ? and user_id = 1", outboxId);
        jdbc.update("update seat_inbox_items set deleted_at = now() where outbox_id = ? and user_id = 2", outboxId);
        List<Map<String, Object>> existingInbox = findInboxItems(outboxId);
        assertThat(existingInbox).hasSize(2);
        assertThat(existingInbox.getFirst().get("read_at")).isNotNull();
        assertThat(existingInbox.getLast().get("deleted_at")).isNotNull();
        jdbc.update("update seat_notification_outbox set status = 'PENDING' where id = ?", outboxId);
        processor.materializePendingOutboxes();

        assertThat(jdbc.queryForObject("select status from seat_notification_outbox where id = ?",
                String.class, outboxId)).isEqualTo("PROCESSING");
        assertThat(jdbc.queryForList("""
                select count(*) from seat_notification_deliveries group by outbox_id
                """, Long.class)).containsExactly(6L);
        assertThat(jdbc.queryForList("""
                select count(*) from seat_inbox_items group by outbox_id
                """, Long.class)).containsExactly(2L);
        assertThat(jdbc.queryForList("""
                select device_id from seat_notification_deliveries
                where outbox_id = ? and user_id = 1 and channel = 'WEB'
                """, Long.class, outboxId)).containsExactlyInAnyOrderElementsOf(
                        jdbc.queryForList("select id from user_devices where user_id = 1", Long.class));
        assertThat(findInboxItems(outboxId)).isEqualTo(existingInbox);
        assertThat(findDeliveries(outboxId)).isEqualTo(materializedDeliveries);
        assertThat(jdbc.queryForList("""
                select channel from seat_notification_deliveries where outbox_id = ? and user_id = 2
                """, String.class, outboxId)).containsExactlyInAnyOrder("WEB", "DISCORD");

        jdbc.update("update seat_notification_deliveries set status = 'DLQ' where outbox_id = ? and channel = 'EMAIL'", outboxId);
        var backlog = deliveryRepository.findReadyBacklog(SeatNotificationDeliveryStatus.PENDING,
                SeatNotificationDeliveryStatus.PROCESSING, SeatNotificationDeliveryStatus.DLQ, LocalDateTime.now());
        assertThat(backlog).anySatisfy(row -> {
            assertThat(row.getChannel().name()).isEqualTo("EMAIL");
            assertThat(row.getDepth()).isZero();
            assertThat(row.getDeadLettered()).isEqualTo(1);
            assertThat(row.getOldestReadyAt()).isNull();
        });
    }

    private Long seedOutboxAndSubscribers() {
        jdbc.update("""
                insert into users (id, email, name, role, discord_id, discord_enabled, email_enabled,
                    web_push_enabled, onboarding_completed)
                values (1, 'first@example.invalid', '첫 번째 구독자', 'USER', 'discord-1', true, true, true, true),
                       (2, 'second@example.invalid', '두 번째 구독자', 'USER', 'discord-2', true, false, true, true)
                """);
        jdbc.update("""
                insert into user_devices (user_id, token, p256dh, auth)
                select id, concat('test-endpoint-', id), 'test-public-key', 'test-auth' from users
                """);
        jdbc.update("""
                insert into subscriptions (course_key, user_id, is_active)
                select 'materialization-course', id, true from users
                """);
        jdbc.update("""
                insert into seat_notification_outbox
                    (course_key, course_name, previous_seats, current_seats, status, version, created_at)
                values ('materialization-course', '테스트 강의', 0, 1, 'PENDING', 0, now())
                """);
        return jdbc.queryForObject("select id from seat_notification_outbox", Long.class);
    }

    private List<Map<String, Object>> findDeliveries(Long outboxId) {
        return jdbc.queryForList("""
                select id, outbox_id, user_id, channel, device_id, status, attempts, idempotency_key, next_attempt_at,
                    locked_until, claim_token, attempt_started, superseded_attempt_tokens, cancelled_at,
                    last_error, dead_lettered_at, version, created_at, updated_at
                from seat_notification_deliveries where outbox_id = ? order by id
                """, outboxId);
    }

    private List<Map<String, Object>> findInboxItems(Long outboxId) {
        return jdbc.queryForList("""
                select id, user_id, read_at, deleted_at
                from seat_inbox_items where outbox_id = ? order by user_id
                """, outboxId);
    }

    @TestComponent
    @Configuration(proxyBeanMethods = false)
    @EnableJpaAuditing
    @EntityScan("bhoon.sugang_helper")
    @EnableJpaRepositories(basePackageClasses = {
        SeatNotificationOutboxRepository.class, SubscriptionRepository.class, UserRepository.class
    })
    @Import({SeatNotificationOutboxProcessor.class, SeatNotificationDeliveryStateService.class,
        SubscriptionQueryService.class, UserNotificationQueryService.class, NotificationChannelPolicy.class})
    static class Config {

        @Bean
        NotificationProperties notificationProperties() {
            return new NotificationProperties(true, true, true);
        }

        @Bean
        SimpleMeterRegistry meterRegistry() {
            return new SimpleMeterRegistry();
        }
    }
}
