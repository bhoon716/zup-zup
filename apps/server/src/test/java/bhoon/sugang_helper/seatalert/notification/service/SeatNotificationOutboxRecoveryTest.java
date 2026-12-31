package bhoon.sugang_helper.seatalert.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import bhoon.sugang_helper.common.api.notifications.NotificationProperties;
import bhoon.sugang_helper.identity.api.notifications.NotificationDevice;
import bhoon.sugang_helper.identity.api.notifications.NotificationRecipient;
import bhoon.sugang_helper.identity.user.service.UserNotificationQueryService;
import bhoon.sugang_helper.seatalert.api.NotificationChannel;
import bhoon.sugang_helper.seatalert.notification.dto.result.SeatNotificationDeliveryClaim;
import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationDelivery;
import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationOutbox;
import bhoon.sugang_helper.seatalert.notification.enums.SeatNotificationDeliveryStatus;
import bhoon.sugang_helper.seatalert.notification.enums.SeatNotificationOutboxStatus;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationDeliveryRepository;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationOutboxRepository;
import bhoon.sugang_helper.seatalert.subscription.service.SubscriptionQueryService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@DataJpaTest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({SeatNotificationOutboxProcessor.class, SeatNotificationDeliveryStateService.class,
        NotificationChannelPolicy.class,
        SeatNotificationOutboxRecoveryTest.TestConfig.class})
class SeatNotificationOutboxRecoveryTest {

    @Autowired
    private SeatNotificationOutboxProcessor processor;

    @Autowired
    private SeatNotificationDeliveryStateService deliveryStateService;

    @Autowired
    private SeatNotificationOutboxRepository outboxRepository;

    @Autowired
    private SeatNotificationDeliveryRepository deliveryRepository;

    @MockitoBean
    private SubscriptionQueryService subscriptionQueryService;

    @MockitoBean
    private UserNotificationQueryService userNotificationQuery;

    @MockitoBean
    private NotificationService notificationService;

    @MockitoBean
    private InboxWebPushNotices webPushNotices;

    @Test
    @DisplayName("저장된 Outbox는 작업자가 재시작한 뒤에도 발송한다")
    void persistedOutboxIsDeliveredAfterAWorkerRestart() {

        SeatNotificationOutbox outbox = outboxRepository.saveAndFlush(SeatNotificationOutbox.builder()
                .courseKey("course-key")
                .courseName("Course")
                .previousSeats(0)
                .currentSeats(1)
                .build());
        NotificationRecipient user = new NotificationRecipient(1L, false, "user@example.com", null,
                true, true, true, "discord-id");
        when(subscriptionQueryService.findActiveRecipientIdsByOutboxId(List.of(outbox.getId())))
                .thenReturn(Map.of(outbox.getId(), List.of(1L)));
        when(userNotificationQuery.findActiveByIdsForShare(List.of(1L))).thenReturn(List.of(user));
        when(userNotificationQuery.findDevicesByUserIds(List.of(1L))).thenReturn(List.of(
                new NotificationDevice(1L, 1L, "web-endpoint", "p256", "auth", "브라우저")));

        when(notificationService.attemptSeatOpening(eq(1L), any(), any(), any(), anyLong()))
                .thenReturn(new SeatDeliveryAttempt("빈자리", "발송 성공", List.of(), null, false));
        processor.materializePendingOutboxes();
        List<SeatNotificationDeliveryClaim> deliveryClaims = deliveryStateService.claimReadyDeliveries();
        deliveryClaims.forEach(processor::processDelivery);


        assertThat(deliveryClaims).hasSize(3)
                .extracting(SeatNotificationDeliveryClaim::channel)
                .containsExactlyInAnyOrder(NotificationChannel.EMAIL, NotificationChannel.WEB, NotificationChannel.DISCORD);
        assertThat(deliveryRepository.findAll())
                .extracting(SeatNotificationDelivery::getChannel)
                .containsExactlyInAnyOrder(NotificationChannel.values());
        assertThat(deliveryRepository.findAll()).allSatisfy(delivery ->
                assertThat(delivery.getStatus()).isEqualTo(SeatNotificationDeliveryStatus.SENT));
        assertThat(deliveryStateService.claimReadyDeliveries()).isEmpty();
        assertThat(outboxRepository.findById(outbox.getId())).get()
                .extracting(SeatNotificationOutbox::getStatus)
                .isEqualTo(SeatNotificationOutboxStatus.COMPLETED);
        for (NotificationChannel channel : NotificationChannel.values()) {
            verify(notificationService).attemptSeatOpening(eq(1L), eq(channel), any(), any(), anyLong());
        }
    }

    @TestConfiguration
    static class TestConfig {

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
