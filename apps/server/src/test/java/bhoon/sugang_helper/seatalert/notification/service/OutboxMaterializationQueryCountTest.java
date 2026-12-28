package bhoon.sugang_helper.seatalert.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import bhoon.sugang_helper.common.api.notifications.NotificationProperties;
import bhoon.sugang_helper.common.persistence.QueryCountSupport;
import bhoon.sugang_helper.identity.user.entity.User;
import bhoon.sugang_helper.identity.user.enums.Role;
import bhoon.sugang_helper.identity.user.repository.UserRepository;
import bhoon.sugang_helper.identity.user.service.UserNotificationQueryService;
import bhoon.sugang_helper.seatalert.api.NotificationChannel;
import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationDelivery;
import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationOutbox;
import bhoon.sugang_helper.seatalert.notification.enums.SeatNotificationDeliveryStatus;
import bhoon.sugang_helper.seatalert.notification.enums.SeatNotificationOutboxStatus;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationDeliveryRepository;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationOutboxRepository;
import bhoon.sugang_helper.seatalert.subscription.entity.Subscription;
import bhoon.sugang_helper.seatalert.subscription.repository.SubscriptionRepository;
import bhoon.sugang_helper.seatalert.subscription.service.SubscriptionQueryService;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@DataJpaTest(showSql = false, properties = {
        "app.notification.outbox.batch-size=10",
        "app.notification.channels.email=true",
        "app.notification.channels.discord=false",
        "app.notification.channels.webpush=false"
})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@EnableConfigurationProperties(NotificationProperties.class)
@Import({SeatNotificationOutboxProcessor.class, SubscriptionQueryService.class,
        UserNotificationQueryService.class, NotificationChannelPolicy.class, QueryCountSupport.Configuration.class})
class OutboxMaterializationQueryCountTest {

    private static final String COURSE_KEY = "query-course";

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private QueryCountSupport sqlCounter;

    @Autowired
    private SeatNotificationOutboxProcessor processor;

    @Autowired
    private SeatNotificationOutboxRepository outboxRepository;

    @Autowired
    private SeatNotificationDeliveryRepository deliveryRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private SubscriptionRepository subscriptionRepository;

    @Autowired
    private UserRepository userRepository;

    @MockitoBean
    private NotificationService notificationService;

    @MockitoBean
    private SeatNotificationDeliveryStateService deliveryStateService;

    @MockitoBean
    private MeterRegistry meterRegistry;

    @MockitoBean
    private InboxWebPushNotices webPushNotices;

    @AfterEach
    void clearData() {
        sqlCounter.reset();
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            entityManager.createQuery("delete from SeatInboxItem").executeUpdate();
            deliveryRepository.deleteAllInBatch();
            outboxRepository.deleteAllInBatch();
            subscriptionRepository.deleteAllInBatch();
            userRepository.deleteAllInBatch();
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 10, 100})
    @DisplayName("발송 작업 일괄 생성은 구독자 수와 무관한 조회 수로 기존 발송과 수신자가 없는 이벤트를 보존한다")
    void outboxBatch(int recipientCount) {

        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        BatchFixture fixture = transaction.execute(status -> saveFixture(recipientCount));


        sqlCounter.start();
        processor.materializePendingOutboxes();
        QueryCountSupport.Counts counts = sqlCounter.stop();


        assertThat(counts.selects()).as("outbox-batch SELECT").isPositive().isLessThanOrEqualTo(8);
        assertThat(counts.writes()).as("outbox-batch DML").isPositive().isLessThanOrEqualTo(3L * recipientCount + 3);
        assertThat(counts.other()).as("outbox-batch 기타 SQL").isZero();
        transaction.executeWithoutResult(status -> assertMaterialized(fixture, recipientCount));
    }

    private BatchFixture saveFixture(int recipientCount) {
        SeatNotificationOutbox first = saveOutbox(COURSE_KEY);
        SeatNotificationOutbox second = saveOutbox(COURSE_KEY);
        SeatNotificationOutbox noSubscribers = saveOutbox("no-subscribers");
        List<Long> recipients = IntStream.range(0, recipientCount).mapToObj(index -> {
            User user = userRepository.save(User.builder().name("수신자").email("recipient-" + index + "@example.com")
                    .role(Role.USER).emailEnabled(true).build());
            subscriptionRepository.save(Subscription.builder().userId(user.getId()).courseKey(COURSE_KEY)
                    .isActive(true).build());
            SeatNotificationDelivery sent = SeatNotificationDelivery.builder().outbox(first).userId(user.getId())
                    .channel(NotificationChannel.EMAIL).build();
            sent.markSent();
            deliveryRepository.save(sent);
            return user.getId();
        }).toList();
        return new BatchFixture(first.getId(), second.getId(), noSubscribers.getId(), recipients);
    }

    private void assertMaterialized(BatchFixture fixture, int recipientCount) {
        assertThat(outboxRepository.findAll()).extracting(SeatNotificationOutbox::getId, SeatNotificationOutbox::getStatus)
                .containsExactlyInAnyOrder(tuple(fixture.firstId(), SeatNotificationOutboxStatus.COMPLETED),
                        tuple(fixture.secondId(), SeatNotificationOutboxStatus.PROCESSING),
                        tuple(fixture.noSubscribersId(), SeatNotificationOutboxStatus.COMPLETED));

        List<SeatNotificationDelivery> deliveries = deliveryRepository.findAll();
        assertThat(deliveries).hasSize(recipientCount * 2)
                .allSatisfy(delivery -> assertThat(delivery.getChannel()).isEqualTo(NotificationChannel.EMAIL));
        assertThat(deliveries.stream().filter(delivery -> delivery.getOutbox().getId().equals(fixture.firstId())))
                .allSatisfy(delivery -> assertThat(delivery.getStatus()).isEqualTo(SeatNotificationDeliveryStatus.SENT))
                .extracting(SeatNotificationDelivery::getUserId).containsExactlyInAnyOrderElementsOf(fixture.recipients());
        assertThat(deliveries.stream().filter(delivery -> delivery.getOutbox().getId().equals(fixture.secondId())))
                .allSatisfy(delivery -> assertThat(delivery.getStatus()).isEqualTo(SeatNotificationDeliveryStatus.PENDING))
                .extracting(SeatNotificationDelivery::getUserId).containsExactlyInAnyOrderElementsOf(fixture.recipients());
        assertThat(entityManager.createQuery("select count(i) from SeatInboxItem i", Long.class).getSingleResult())
                .isEqualTo(recipientCount * 2L);
    }

    private SeatNotificationOutbox saveOutbox(String courseKey) {
        return outboxRepository.save(SeatNotificationOutbox.builder().courseKey(courseKey).courseName(courseKey)
                .previousSeats(0).currentSeats(1).build());
    }

    private record BatchFixture(Long firstId, Long secondId, Long noSubscribersId, List<Long> recipients) {
    }
}
