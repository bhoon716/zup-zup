package bhoon.sugang_helper.seatalert.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.common.api.notifications.NotificationProperties;
import bhoon.sugang_helper.common.redis.RedisService;
import bhoon.sugang_helper.identity.api.notifications.NotificationDevice;
import bhoon.sugang_helper.identity.api.notifications.NotificationRecipient;
import bhoon.sugang_helper.identity.api.notifications.WebPushSubscriptionManagement;
import bhoon.sugang_helper.identity.events.UserWithdrawnEvent;
import bhoon.sugang_helper.identity.events.WebPushDeviceRemovedEvent;
import bhoon.sugang_helper.identity.events.WebPushDisabledEvent;
import bhoon.sugang_helper.identity.user.service.UserNotificationQueryService;
import bhoon.sugang_helper.seatalert.api.NotificationChannel;
import bhoon.sugang_helper.seatalert.notification.client.NotificationProviderResilience;
import bhoon.sugang_helper.seatalert.notification.client.NotificationSender;
import bhoon.sugang_helper.seatalert.notification.dto.provider.NotificationTarget;
import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationDelivery;
import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationOutbox;
import bhoon.sugang_helper.seatalert.notification.enums.SeatNotificationDeliveryStatus;
import bhoon.sugang_helper.seatalert.notification.enums.SeatNotificationOutboxStatus;
import bhoon.sugang_helper.seatalert.notification.exception.NotificationProviderException;
import bhoon.sugang_helper.seatalert.notification.repository.NotificationHistoryRepository;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationDeliveryRepository;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationOutboxRepository;
import bhoon.sugang_helper.seatalert.subscription.service.SubscriptionQueryService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@DataJpaTest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({SeatNotificationOutboxProcessor.class, SeatNotificationDeliveryStateService.class,
        NotificationService.class, NotificationChannelPolicy.class, InboxWebPushNotices.class, WebPushDeliveryTest.TestConfig.class})
class WebPushDeliveryTest {

    private static final String COURSE_KEY = "course-key";
    private static final String FIRST = "first-endpoint";
    private static final String SECOND = "second-endpoint";
    private static final List<String> TARGETS = List.of(FIRST, SECOND);

    @Autowired private SeatNotificationOutboxProcessor processor;

    @Autowired
    private SeatNotificationDeliveryStateService deliveryStateService;

    @Autowired private SeatNotificationOutboxRepository outboxes;

    @Autowired private SeatNotificationDeliveryRepository deliveries;

    @Autowired private NotificationHistoryRepository histories;

    @MockitoBean private SubscriptionQueryService subscriptions;

    @MockitoBean private UserNotificationQueryService users;

    @MockitoBean private RedisService redisService;

    @MockitoBean private NotificationSender sender;

    @MockitoBean private NotificationProviderResilience resilience;

    @MockitoBean private InboxDeliveryNotices notices;

    @MockitoBean private WebPushSubscriptionManagement webPushSubscriptions;

    private final List<NotificationDevice> devices = new ArrayList<>();
    private final List<String> attemptedTargets = new ArrayList<>();
    private final List<String> attemptedKeys = new ArrayList<>();
    private SeatNotificationOutbox outbox;

    @BeforeEach
    void setUp() {
        deliveries.deleteAll();
        histories.deleteAll();
        outboxes.deleteAll();
        NotificationRecipient user = new NotificationRecipient(1L, false, "user@example.com", null,
                false, true, false, null);
        when(users.findActiveByIdsForShare(List.of(1L))).thenReturn(List.of(user));
        when(users.findById(1L)).thenReturn(Optional.of(user));
        when(users.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(user));
        when(users.findDevicesByUserIds(List.of(1L))).thenAnswer(ignored -> List.copyOf(devices));
        when(users.findDevicesByUserId(anyLong())).thenAnswer(ignored -> List.copyOf(devices));
        when(sender.supports(NotificationChannel.WEB)).thenReturn(true);
        when(webPushSubscriptions.deleteInvalidSubscription(any()))
                .thenAnswer(invocation -> devices.remove(invocation.getArgument(0)));
        doAnswer(invocation -> {
            ((Runnable) invocation.getArgument(1)).run();
            return null;
        }).when(resilience).execute(any(), any());
        outbox = outboxes.saveAndFlush(SeatNotificationOutbox.builder()
                .courseKey(COURSE_KEY).courseName("Course").previousSeats(0).currentSeats(1).build());
        when(subscriptions.findActiveRecipientIdsByOutboxId(List.of(outbox.getId())))
                .thenReturn(Map.of(outbox.getId(), List.of(1L)));
        devices.add(device(FIRST));
        devices.add(device(SECOND));
    }

    @ParameterizedTest
    @DisplayName("만료된 구독이 다른 기기의 발송을 막지 않는다")
    @ValueSource(strings = {FIRST, SECOND})
    void expiredSubscriptionDoesNotPreventDeliveryToTheOtherDevice(String expired) {

        stubSender(target -> {
            if (target.equals(expired)) {
                throw invalidSubscription();
            }
        });


        processReadyDelivery();


        assertThat(attemptedTargets).containsExactly(FIRST, SECOND);
        assertThat(deliveries.findAll()).extracting(SeatNotificationDelivery::getStatus)
                .containsExactlyInAnyOrder(SeatNotificationDeliveryStatus.SENT, SeatNotificationDeliveryStatus.CANCELLED);
        assertOutbox(SeatNotificationOutboxStatus.COMPLETED);
        assertSuccessfulHistory();
        NotificationDevice device = device(expired);
        verify(notices).recordFailure(1L, "seat:" + delivery(expired).getId() + ":" + device.id(),
                COURSE_KEY, "Course", NotificationChannel.WEB, device.alias());
        verify(notices, never()).recordReregistration(any(), any(), any(), any());
        assertThat(deliveryStateService.claimReadyDeliveries(1)).isEmpty();
    }

    @Test
    @DisplayName("모든 구독이 만료되면 무효 주소로 재시도하지 않고 발송을 종료한다")
    void allExpiredSubscriptionsEndDelivery() {
        stubSender(target -> {
            throw invalidSubscription();
        });

        processReadyDelivery();

        assertThat(attemptedTargets).containsExactly(FIRST, SECOND);
        assertThat(devices).isEmpty();
        assertThat(deliveries.findAll()).extracting(SeatNotificationDelivery::getStatus)
                .containsExactlyInAnyOrder(SeatNotificationDeliveryStatus.CANCELLED, SeatNotificationDeliveryStatus.CANCELLED);
        assertOutbox(SeatNotificationOutboxStatus.COMPLETED);
        assertThat(histories.findAll()).isEmpty();
        assertThat(deliveryStateService.claimReadyDeliveries(1)).isEmpty();
    }

    @Test
    @DisplayName("선점한 기기를 삭제하면 해당 작업만 제거하고 다른 기기로 보낸다")
    void removesOnlyDeletedDevice() {
        processor.materializePendingOutboxes();
        var claims = deliveryStateService.claimReadyDeliveries(2);
        stubSender(target -> { });

        deliveryStateService.onWebPushDeviceRemoved(new WebPushDeviceRemovedEvent(1L, device(FIRST).id()));
        claims.forEach(processor::processDelivery);

        assertThat(deliveries.findAll()).extracting(SeatNotificationDelivery::getDeviceId)
                .containsExactly(device(SECOND).id());
        assertThat(attemptedTargets).containsExactly(SECOND);
        assertSuccessfulHistory();
        assertOutbox(SeatNotificationOutboxStatus.COMPLETED);
    }

    @Test
    @DisplayName("발송 직전에 사라진 기기는 성공으로 기록하거나 다시 시도하지 않는다")
    void skipsMissingDevice() {
        devices.removeLast();
        processor.materializePendingOutboxes();
        devices.clear();

        processReadyDelivery();

        assertThat(delivery(FIRST).getStatus()).isEqualTo(SeatNotificationDeliveryStatus.CANCELLED);
        assertThat(histories.findAll()).isEmpty();
        verify(notices, never()).recordReregistration(any(), any(), any(), any());
        assertOutbox(SeatNotificationOutboxStatus.COMPLETED);
    }

    @Test
    @DisplayName("이전 구독 만료 응답은 갱신된 키를 삭제하거나 과거 알림을 재발송하지 않는다")
    void refreshDuringSendKeepsNewSubscription() {
        devices.removeLast();
        stubSender(target -> {
            devices.set(0, new NotificationDevice(device(FIRST).id(), 1L, FIRST, "new-key", "new-auth", "브라우저"));
            throw invalidSubscription();
        });

        processReadyDelivery();

        assertThat(devices).hasSize(1);
        assertThat(deliveryStateService.claimReadyDeliveries(1)).isEmpty();
        assertOutbox(SeatNotificationOutboxStatus.COMPLETED);
    }

    @Test
    @DisplayName("기기가 없으면 이메일과 디스코드만 발송하고 기기 등록을 안내하지 않는다")
    void sendsOtherChannelsWithoutDevice() {
        devices.clear();
        var user = new NotificationRecipient(1L, false, "user@example.com", null, true, true, true, "discord");
        when(users.findActiveByIdsForShare(List.of(1L))).thenReturn(List.of(user));
        when(users.findById(1L)).thenReturn(Optional.of(user));
        when(sender.supports(any())).thenReturn(true);
        stubSender(target -> { });

        processReadyDelivery();

        assertThat(attemptedTargets).containsExactlyInAnyOrder("user@example.com", "discord");
        verify(notices, never()).recordReregistration(any(), any(), any(), any());
        assertOutbox(SeatNotificationOutboxStatus.COMPLETED);
    }

    @Test
    @DisplayName("탈퇴 시 웹 푸시 작업을 취소한다")
    void withdrawalCancelsDelivery() {
        devices.removeLast();
        processor.materializePendingOutboxes();

        deliveryStateService.onUserWithdrawn(new UserWithdrawnEvent(1L));

        assertThat(delivery(FIRST).getStatus()).isEqualTo(SeatNotificationDeliveryStatus.CANCELLED);
        assertOutbox(SeatNotificationOutboxStatus.COMPLETED);
    }

    @Test
    @DisplayName("재시도 대기 중 기기를 삭제하면 예약 작업도 제거한다")
    void removesRetry() {
        devices.removeLast();
        stubSender(target -> {
            throw new IllegalStateException();
        });
        processReadyDelivery();
        assertThat(delivery(FIRST).getAttempts()).isEqualTo(1);

        deliveryStateService.onWebPushDeviceRemoved(new WebPushDeviceRemovedEvent(1L, device(FIRST).id()));

        assertThat(deliveries.findAll()).isEmpty();
        assertOutbox(SeatNotificationOutboxStatus.COMPLETED);
    }

    @Test
    @DisplayName("웹 푸시를 끄면 대기 중인 기기별 작업을 취소한다")
    void disabledWebCancelsDelivery() {
        processor.materializePendingOutboxes();

        deliveryStateService.onWebPushDisabled(new WebPushDisabledEvent(1L));

        assertThat(deliveryStateService.claimReadyDeliveries(1)).isEmpty();
        assertOutbox(SeatNotificationOutboxStatus.COMPLETED);
    }

    @ParameterizedTest
    @DisplayName("일시 실패한 기기만 같은 멱등 키로 다시 발송한다")
    @ValueSource(ints = {0, 1})
    void retriesOnlyFailedDevice(int failedTargetIndex) {
        String failed = TARGETS.get(failedTargetIndex);
        stubSender(target -> {
            if (target.equals(failed)) {
                throw new NotificationProviderException(ErrorCode.WEB_PUSH_SEND_ERROR,
                        true, "OUTAGE", 503, null);
            }
        });

        processReadyDelivery();

        assertThat(attemptedTargets).containsExactlyElementsOf(TARGETS);
        assertThat(delivery(failed).getStatus()).isEqualTo(SeatNotificationDeliveryStatus.PENDING);
        assertSuccessfulHistory();
        assertOutbox(SeatNotificationOutboxStatus.PROCESSING);
        makeReady(failed);
        stubSender(target -> { });

        processReadyDelivery();

        assertThat(attemptedTargets).containsExactly(FIRST, SECOND, failed);
        assertThat(attemptedKeys.get(2)).isEqualTo(attemptedKeys.get(failedTargetIndex));
        assertThat(attemptedKeys.get(0)).isNotEqualTo(attemptedKeys.get(1));
        assertThat(histories.findAll()).hasSize(2);
        assertOutbox(SeatNotificationOutboxStatus.COMPLETED);
    }

    @Test
    @DisplayName("기본 재시도 간격은 1분이며 최초 포함 열 번째 실패에만 최종 실패한다")
    void retriesTenTimes() {
        devices.removeLast();
        stubSender(target -> {
            throw new IllegalStateException();
        });

        for (int i = 1; i <= 10; i++) {
            LocalDateTime before = LocalDateTime.now();
            processReadyDelivery();

            SeatNotificationDelivery delivery = delivery(FIRST);
            assertThat(delivery.getAttempts()).isEqualTo(i);
            if (i < 10) {
                assertThat(delivery.getNextAttemptAt())
                        .isBetween(before.plusSeconds(59), LocalDateTime.now().plusSeconds(61));
                assertThat(delivery.getStatus()).isEqualTo(SeatNotificationDeliveryStatus.PENDING);
                makeReady(FIRST);
            }
        }
        assertOutbox(SeatNotificationOutboxStatus.DLQ);
        assertThat(attemptedTargets).hasSize(10);
    }

    @Test
    @DisplayName("제공자가 더 긴 대기를 요구하면 해당 기기의 예약 시각만 늦춘다")
    void honorsRetryAfter() {
        stubSender(target -> {
            throw new NotificationProviderException(ErrorCode.WEB_PUSH_SEND_ERROR,
                    true, "LIMIT", 429, FIRST.equals(target) ? 180L : 1L, null);
        });

        LocalDateTime before = LocalDateTime.now();
        processReadyDelivery();

        assertThat(delivery(FIRST).getNextAttemptAt()).isAfter(before.plusSeconds(179));
        assertThat(delivery(SECOND).getNextAttemptAt())
                .isBetween(before.plusSeconds(59), LocalDateTime.now().plusSeconds(61));
    }

    @Test
    @DisplayName("영구 오류가 발생한 기기만 즉시 최종 실패한다")
    void otherPermanentWebPushErrorsAreNotIgnored() {
        stubSender(target -> {
            if (target.equals(SECOND)) {
                throw new NotificationProviderException(ErrorCode.WEB_PUSH_MISSING_KEYS,
                        false, "MISSING_KEYS", null, null);
            }
        });

        processReadyDelivery();

        assertThat(delivery(SECOND).getStatus()).isEqualTo(SeatNotificationDeliveryStatus.DLQ);
        assertThat(delivery(FIRST).getStatus()).isEqualTo(SeatNotificationDeliveryStatus.SENT);
        assertSuccessfulHistory();
        assertOutbox(SeatNotificationOutboxStatus.DLQ);
    }

    private void makeReady(String target) {
        SeatNotificationDelivery delivery = delivery(target);
        ReflectionTestUtils.setField(delivery, "nextAttemptAt", LocalDateTime.now().minusSeconds(1));
        deliveries.saveAndFlush(delivery);
    }

    private void stubSender(Consumer<String> send) {
        doAnswer(invocation -> {
            String target = invocation.getArgument(0, NotificationTarget.class).getRecipient();
            attemptedTargets.add(target);
            attemptedKeys.add(invocation.getArgument(3));
            send.accept(target);
            return null;
        }).when(sender).sendDelivery(any(), anyString(), anyString(), anyString(), anyString());
    }

    private void processReadyDelivery() {
        processor.materializePendingOutboxes();
        var claims = deliveryStateService.claimReadyDeliveries(10);
        assertThat(claims).isNotEmpty();
        claims.forEach(processor::processDelivery);
    }

    private SeatNotificationDelivery delivery(String target) {
        return deliveries.findAll().stream()
                .filter(delivery -> device(target).id().equals(delivery.getDeviceId()))
                .findFirst().orElseThrow();
    }

    private void assertOutbox(SeatNotificationOutboxStatus outboxStatus) {
        assertThat(outboxes.findById(outbox.getId())).get()
                .extracting(SeatNotificationOutbox::getStatus).isEqualTo(outboxStatus);
    }

    private void assertSuccessfulHistory() {
        assertThat(histories.findAll()).singleElement().satisfies(history -> {
            assertThat(history.getUserId()).isEqualTo(1L);
            assertThat(history.getCourseKey()).isEqualTo(COURSE_KEY);
            assertThat(history.getChannel()).isEqualTo(NotificationChannel.WEB);
        });
    }

    private static NotificationDevice device(String endpoint) {
        Long id = endpoint.equals(FIRST) ? 10L : 11L;
        return new NotificationDevice(id, 1L, endpoint, "p256", "auth", "브라우저 " + id);
    }

    private static NotificationProviderException invalidSubscription() {
        return new NotificationProviderException(ErrorCode.WEB_PUSH_INVALID_SUBSCRIPTION,
                false, "INVALID_RECIPIENT", 410, null);
    }

    @TestConfiguration
    static class TestConfig {
        @Bean NotificationProperties notificationProperties() {
            return new NotificationProperties(true, true, true);
        }

        @Bean SimpleMeterRegistry meterRegistry() {
            return new SimpleMeterRegistry();
        }
    }
}
