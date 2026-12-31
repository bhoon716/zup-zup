package bhoon.sugang_helper.seatalert.notification.service;

import static bhoon.sugang_helper.seatalert.notification.enums.SeatInboxView.SEAT_ALERTS;
import static bhoon.sugang_helper.seatalert.notification.enums.SeatNotificationDeliveryStatus.CANCELLED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import bhoon.sugang_helper.academic.api.catalog.CourseCatalog;
import bhoon.sugang_helper.academic.api.catalog.TrackedSemesterQuery;
import bhoon.sugang_helper.common.api.notifications.NotificationProperties;
import bhoon.sugang_helper.common.config.TestContainerFixtures;
import bhoon.sugang_helper.identity.auth.service.SessionInvalidator;
import bhoon.sugang_helper.identity.user.dto.command.RegisterDeviceCommand;
import bhoon.sugang_helper.identity.user.dto.command.UpdateSettingsCommand;
import bhoon.sugang_helper.identity.user.entity.User;
import bhoon.sugang_helper.identity.user.enums.Role;
import bhoon.sugang_helper.identity.user.repository.UserRepository;
import bhoon.sugang_helper.identity.user.service.EmailVerificationService;
import bhoon.sugang_helper.identity.user.service.UserDeviceService;
import bhoon.sugang_helper.identity.user.service.UserIdentityQueryService;
import bhoon.sugang_helper.identity.user.service.WebPushEndpointValidator;
import bhoon.sugang_helper.identity.user.service.UserNotificationQueryService;
import bhoon.sugang_helper.identity.user.service.UserService;
import bhoon.sugang_helper.seatalert.api.NotificationChannel;
import bhoon.sugang_helper.seatalert.notification.dto.response.SeatInboxItemResponse;
import bhoon.sugang_helper.seatalert.notification.dto.result.SeatNotificationDeliveryClaim;
import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationOutbox;
import bhoon.sugang_helper.seatalert.notification.enums.SeatInboxReadFilter;
import bhoon.sugang_helper.seatalert.notification.enums.SeatInboxSort;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationDeliveryRepository;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationOutboxRepository;
import bhoon.sugang_helper.seatalert.subscription.entity.Subscription;
import bhoon.sugang_helper.seatalert.subscription.repository.SubscriptionRepository;
import bhoon.sugang_helper.seatalert.subscription.service.SubscriptionAccountLifecycleService;
import bhoon.sugang_helper.seatalert.subscription.service.SubscriptionQueryService;
import bhoon.sugang_helper.seatalert.subscription.service.SubscriptionService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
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
@Import({SeatInboxService.class, SeatNotificationOutboxProcessor.class, SeatNotificationDeliveryStateService.class,
        NotificationChannelPolicy.class, UserIdentityQueryService.class, UserNotificationQueryService.class,
        UserService.class, UserDeviceService.class, WebPushEndpointValidator.class,
        SubscriptionQueryService.class, SubscriptionAccountLifecycleService.class,
        SubscriptionService.class, SeatInboxMySqlTest.TestConfig.class})
@MockitoBean(types = {NotificationService.class, InboxWebPushNotices.class,
    SessionInvalidator.class, EmailVerificationService.class, CourseCatalog.class, TrackedSemesterQuery.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SeatInboxMySqlTest {

    private static final String WEB_OWNER = "web-waiting@example.invalid";
    private static final String CANCEL_OWNER = "cancel-inbox-owner@example.invalid";
    private static final String STARTED_OWNER = "started-inbox-owner@example.invalid";
    private static final String RECLAIM_OWNER = "reclaim-inbox-owner@example.invalid";
    private static final String LOCK_OWNER = "lock-inbox-owner@example.invalid";
    private static final String RACING_OWNER = "racing-inbox-owner@example.invalid";
    private static final String OWNER = "inbox-owner@example.invalid";
    private static final String WITHDRAWING_OWNER = "withdrawing-inbox-owner@example.invalid";
    private static final String SEARCH_NAME = "SQL%_! 분석";
    private static final String DECOY_NAME = "SQLXYZ! 분석";
    private static final String SEARCH_TERM = "sql%_!";
    private static final String SEARCH_KEY = "seat-inbox-search";
    private static final String UNEXPECTED_FAILURE = "UNEXPECTED";

    @Container
    static final MySQLContainer<?> MYSQL = TestContainerFixtures.mysql();

    @Autowired private UserRepository users;

    @Autowired private UserService userService;

    @Autowired private UserDeviceService deviceService;

    @Autowired private SubscriptionRepository subscriptions;

    @Autowired private SubscriptionService subscriptionService;

    @Autowired private SeatNotificationDeliveryStateService deliveryStateService;

    @Autowired private NotificationService notificationService;

    @Autowired private SeatNotificationOutboxRepository outboxes;

    @Autowired private SeatNotificationDeliveryRepository deliveries;

    @Autowired private PlatformTransactionManager transactionManager;

    @Autowired private SeatNotificationOutboxProcessor processor;

    @Autowired private SeatInboxService inbox;

    @Autowired private JdbcTemplate jdbc;

    @MockitoSpyBean private SubscriptionQueryService subscriptionQuery;

    @DynamicPropertySource
    static void dataSource(DynamicPropertyRegistry properties) {
        TestContainerFixtures.registerMySql(properties, MYSQL);
    }

    @Test
    @WithMockUser(username = WEB_OWNER)
    @DisplayName("외부 채널과 관계없이 알림함에 남기며 기기 삭제와 재등록으로 과거 알림을 보내지 않는다")
    void webDeviceRemovalAndRegistration() {
        String courseKey = "web-device-course";
        Long owner = subscribe(WEB_OWNER, courseKey);
        userService.updateSettings(new UpdateSettingsCommand(null, false, false, false));
        Long disabled = saveOutbox(courseKey, "외부 채널 꺼짐");
        processor.materializePendingOutboxes();
        userService.updateSettings(new UpdateSettingsCommand(null, false, true, false));
        Long missing = saveOutbox(courseKey, "기기 없음");
        processor.materializePendingOutboxes();
        var registration = new RegisterDeviceCommand(
                "https://fcm.googleapis.com/fcm/send/fixture-registration", "public-key", "auth", "브라우저");

        deviceService.registerDevice(registration);
        Long pending = saveOutbox(courseKey, "발송 전 삭제");
        processor.materializePendingOutboxes();
        assertThat(status(deliveryId(pending, owner))).isEqualTo("PENDING");
        deviceService.unregisterDevice(registration.token());
        Long delayed = saveOutbox(courseKey, "작업 생성 지연");
        deviceService.registerDevice(registration);
        processor.materializePendingOutboxes();
        Long current = saveOutbox(courseKey, "재등록 후 발생");
        processor.materializePendingOutboxes();

        assertThat(jdbc.queryForList("select outbox_id from seat_notification_deliveries where user_id = ?",
                Long.class, owner)).containsExactly(current);
        assertThat(jdbc.queryForList("select outbox_id from seat_inbox_items where user_id = ?", Long.class, owner))
                .containsExactlyInAnyOrder(disabled, missing, pending, delayed, current);
        for (Long event : List.of(disabled, missing, pending, delayed)) {
            assertThat(outboxes.findById(event).orElseThrow().getStatus().name()).isEqualTo("COMPLETED");
        }
    }

    @Test
    @WithMockUser(username = OWNER)
    @DisplayName("알림함은 오래된 발생 시각과 강의 정보를 보존하고 Outbox가 삭제된 뒤에도 조회된다")
    void snapshotSurvivesOutboxDeletion() {

        subscribe(OWNER, SEARCH_KEY);
        Long eventId = saveOutbox(SEARCH_KEY, SEARCH_NAME);
        Long decoyId = saveOutbox(SEARCH_KEY, DECOY_NAME);
        LocalDateTime occurredAt = LocalDateTime.of(2024, 3, 4, 10, 0);
        jdbc.update("update seat_notification_outbox set created_at = ? where id = ?", occurredAt, eventId);


        processor.materializePendingOutboxes();
        outboxes.deleteAllById(List.of(eventId, decoyId));
        Long newestId = inbox.getInbox(SEAT_ALERTS, null, null, null, "sql", SeatInboxSort.NEWEST, 0)
                .getContent().getFirst().id();
        inbox.markRead(newestId);
        var unreadFirst = inbox.getInbox(SEAT_ALERTS, null, null, null, "sql", SeatInboxSort.UNREAD_FIRST, 0).getContent();
        var unread = inbox.getInbox(SEAT_ALERTS, SeatInboxReadFilter.UNREAD, null, SEARCH_TERM, null, SeatInboxSort.NEWEST, 0)
                .getContent();
        assertThat(unread).hasSize(1);
        inbox.markRead(unread.getFirst().id());


        assertThat(unreadFirst).extracting(SeatInboxItemResponse::courseName).containsExactly(SEARCH_NAME, DECOY_NAME);
        assertThat(inbox.getInbox(SEAT_ALERTS, SeatInboxReadFilter.READ, null, SEARCH_TERM, null, SeatInboxSort.NEWEST, 0)
                .getContent())
                .singleElement().satisfies(item -> {
                    assertThat(item.courseKey()).isEqualTo(SEARCH_KEY);
                    assertThat(item.courseName()).isEqualTo(SEARCH_NAME);
                    assertThat(item.availableSeats()).isEqualTo(1);
                    assertThat(item.occurredAt()).isEqualTo(occurredAt);
                    assertThat(item.readAt()).isNotNull();
                });
        assertThatThrownBy(() -> jdbc.update("""
                insert into seat_inbox_items (outbox_id, user_id, course_key, course_name, available_seats, occurred_at)
                select outbox_id, user_id, course_key, course_name, available_seats, occurred_at
                from seat_inbox_items where id = ?
                """, unread.getFirst().id())).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @WithMockUser(username = WITHDRAWING_OWNER)
    @DisplayName("구독을 읽은 뒤 탈퇴가 커밋된 경우 알림함에는 활성 계정만 기록한다")
    void withdrawalAfterSubscriptionSnapshotExcludesTheAccount() throws Exception {

        String courseKey = "seat-inbox-withdrawal";
        subscribe(WITHDRAWING_OWNER, courseKey);
        Long activeOwner = subscribe("active-inbox-owner@example.invalid", courseKey);
        Long eventId = saveOutbox(courseKey, "동시 탈퇴 검증");
        CountDownLatch selected = new CountDownLatch(1);
        CountDownLatch withdrawn = new CountDownLatch(1);
        doAnswer(invocation -> {
            Object candidates = invocation.callRealMethod();
            selected.countDown();
            assertThat(withdrawn.await(10, TimeUnit.SECONDS)).isTrue();
            return candidates;
        }).when(subscriptionQuery).findActiveRecipientIdsByOutboxId(List.of(eventId));


        try (var executor = Executors.newSingleThreadExecutor()) {
            var materialized = executor.submit(processor::materializePendingOutboxes);
            try {
                assertThat(selected.await(10, TimeUnit.SECONDS)).isTrue();
                userService.withdraw();
            } finally {
                withdrawn.countDown();
            }
            materialized.get(10, TimeUnit.SECONDS);
        }


        assertThat(jdbc.queryForList("select user_id from seat_inbox_items where outbox_id = ?", Long.class, eventId))
                .containsExactly(activeOwner);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @WithMockUser(username = CANCEL_OWNER)
    @DisplayName("단건과 전체 해제는 해당 구독의 대기·재시도·선점 작업만 취소한다")
    void unsubscribeCancelsOnlyMatchingUnstartedDeliveries(boolean all) {
        String course = "cancel-course-" + all;
        String otherCourse = "cancel-other-course-" + all;
        Long owner = users.findByEmail(CANCEL_OWNER).map(User::getId)
                .orElseGet(() -> createUser(CANCEL_OWNER, true));
        Long subscriptionId = subscribeUser(owner, course);
        subscribeUser(owner, otherCourse);
        Long otherUser = createUser("cancel-other-" + all + "@example.invalid", true);
        subscribeUser(otherUser, course);
        Long event = saveOutbox(course, "취소 범위 검증");
        Long retryEvent = saveOutbox(course, "재시도 취소 검증");
        Long pendingEvent = saveOutbox(course, "대기 취소 검증");
        Long sentEvent = saveOutbox(course, "발송 성공 보존");
        Long deadEvent = saveOutbox(course, "최종 실패 보존");
        Long otherEvent = saveOutbox(otherCourse, "다른 과목 검증");
        processor.materializePendingOutboxes();
        Long claimedId = deliveryId(event, owner);
        Long retryId = deliveryId(retryEvent, owner);
        Long pendingId = deliveryId(pendingEvent, owner);
        Long sentId = deliveryId(sentEvent, owner);
        Long deadId = deliveryId(deadEvent, owner);
        jdbc.update("update seat_notification_deliveries set status = 'SENT' where id = ?", sentId);
        jdbc.update("update seat_notification_deliveries set status = 'DLQ', dead_lettered_at = now(6) where id = ?", deadId);
        jdbc.update("update seat_notification_deliveries set attempts = 1, next_attempt_at = now(6) + interval 1 hour where id = ?",
                retryId);
        SeatNotificationDeliveryClaim claim = deliveryStateService.claimReadyDeliveries(100).stream()
                .filter(candidate -> candidate.deliveryId().equals(claimedId)).findFirst().orElseThrow();
        jdbc.update("update seat_notification_deliveries set status = 'PENDING', claim_token = null, locked_until = null where id = ?",
                pendingId);

        if (all) {
            subscriptionService.unsubscribeAll();
        } else {
            subscriptionService.unsubscribe(subscriptionId);
        }
        processor.processDelivery(claim);

        verifyNoInteractions(notificationService);
        assertThat(List.of(status(claimedId), status(retryId), status(pendingId))).containsOnly(CANCELLED.name());
        assertThat(status(sentId)).isEqualTo("SENT");
        assertThat(status(deadId)).isEqualTo("DLQ");
        assertThat(status(deliveryId(event, otherUser))).isIn("PENDING", "PROCESSING");
        assertThat(status(deliveryId(otherEvent, owner))).isEqualTo(all ? CANCELLED.name() : "PROCESSING");
        assertThat(jdbc.queryForObject("select count(*) from seat_inbox_items where outbox_id = ? and user_id = ?",
                Long.class, event, owner)).isEqualTo(1L);

        jdbc.update("update seat_notification_deliveries set next_attempt_at = now(6), locked_until = now(6) - interval 1 second "
                + "where id in (?, ?, ?)", claimedId, retryId, pendingId);
        subscribeUser(owner, course);
        jdbc.update("update subscriptions set created_at = now(6) - interval 1 second where user_id = ? and course_key = ?",
                owner, course);
        Long newEvent = saveOutbox(course, "재구독 후 새 여석");
        processor.materializePendingOutboxes();

        assertThat(status(deliveryId(newEvent, owner))).isEqualTo("PENDING");
        assertThat(deliveryStateService.claimReadyDeliveries(100)).extracting(SeatNotificationDeliveryClaim::deliveryId)
                .doesNotContain(claimedId, retryId, pendingId);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @WithMockUser(username = STARTED_OWNER)
    @DisplayName("발송 시작 후 해제되면 이미 시작한 응답을 기록하고 추가 시도는 종료한다")
    void unsubscribeDuringStartedAttemptPreservesResult(boolean sent) {
        String course = "started-course-" + sent;
        Long owner = users.findByEmail(STARTED_OWNER).map(User::getId)
                .orElseGet(() -> createUser(STARTED_OWNER, true));
        Long subscriptionId = subscribeUser(owner, course);
        Long event = saveOutbox(course, "발송 시작 경합 검증");
        processor.materializePendingOutboxes();
        Long id = deliveryId(event, owner);
        SeatNotificationDeliveryClaim claim = deliveryStateService.claimReadyDeliveries(100).stream()
                .filter(candidate -> candidate.deliveryId().equals(id)).findFirst().orElseThrow();
        when(notificationService.attemptSeatOpening(anyLong(), any(NotificationChannel.class), any(), anyString(), anyLong()))
                .thenAnswer(invocation -> {
                    assertThat(jdbc.queryForObject("select attempt_started from seat_notification_deliveries where id = ?",
                            Boolean.class, id)).isTrue();
                    subscriptionService.unsubscribe(subscriptionId);
                    return sent ? new SeatDeliveryAttempt("빈자리", "발송 완료", List.of(), null, false)
                            : new SeatDeliveryAttempt(null, null, List.of(), new IllegalStateException(), false);
                });

        processor.processDelivery(claim);
        processor.processDelivery(claim);

        assertThat(status(id)).isEqualTo(CANCELLED.name());
        assertThat(jdbc.queryForObject("select last_error from seat_notification_deliveries where id = ?", String.class, id))
                .isEqualTo(sent ? null : UNEXPECTED_FAILURE);
        assertThat(jdbc.queryForObject("select count(*) from notification_histories where course_key = ?", Long.class, course))
                .isEqualTo(sent ? 1L : 0L);
        assertThat(jdbc.queryForObject("select status from seat_notification_outbox where id = ?", String.class, event))
                .isEqualTo("COMPLETED");
    }

    @Test
    @WithMockUser(username = LOCK_OWNER)
    @DisplayName("다른 대기 행이 잠겨 있어도 워커가 우선순위 작업을 선점하고 구독 해제도 완료한다")
    void workerClaimDoesNotLockOtherReadyRows() {
        String course = "lock-order-course";
        Long owner = createUser(LOCK_OWNER, true);
        Long subscriptionId = subscribeUser(owner, course);
        Long firstEvent = saveOutbox(course, "낮은 ID");
        Long secondEvent = saveOutbox(course, "높은 ID");
        processor.materializePendingOutboxes();
        Long firstId = deliveryId(firstEvent, owner);
        Long secondId = deliveryId(secondEvent, owner);
        jdbc.update("update seat_notification_deliveries set next_attempt_at = '2000-01-02' where id = ?", firstId);
        jdbc.update("update seat_notification_deliveries set next_attempt_at = '2000-01-01' where id = ?", secondId);
        TransactionTemplate cancellation = new TransactionTemplate(transactionManager);
        cancellation.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

        try (var executor = Executors.newSingleThreadExecutor()) {
            cancellation.executeWithoutResult(status -> {
                assertThat(deliveries.findByIdForUpdate(firstId)).isPresent();
                var claimed = executor.submit(() -> deliveryStateService.claimReadyDeliveries(1));
                assertThat(claimed).succeedsWithin(Duration.ofSeconds(5))
                        .satisfies(result -> assertThat(result).extracting(SeatNotificationDeliveryClaim::deliveryId)
                                .containsExactly(secondId));
                subscriptionService.unsubscribe(subscriptionId);
            });
        }

        assertThat(List.of(status(firstId), status(secondId))).containsOnly(CANCELLED.name());
        assertThat(subscriptions.findById(subscriptionId)).isEmpty();
    }

    @Test
    @WithMockUser(username = RECLAIM_OWNER)
    @DisplayName("재선점과 구독 해제가 일어나도 이전에 시작한 발송은 모두 한 번씩 정산된다")
    void unsubscribeAfterLeaseReclaimsPreservesStartedAttempts() {
        String course = "reclaim-attempt-course";
        Long owner = createUser(RECLAIM_OWNER, true);
        Long subscriptionId = subscribeUser(owner, course);
        Long event = saveOutbox(course, "만료된 리스의 발송 결과");
        processor.materializePendingOutboxes();
        Long id = deliveryId(event, owner);

        SeatNotificationDeliveryClaim first = claimDelivery(id);
        assertThat(deliveryStateService.startAttempt(first)).isNotNull();
        expireLease(id);
        SeatNotificationDeliveryClaim second = claimDelivery(id);
        assertThat(deliveryStateService.startAttempt(second)).isNotNull();
        expireLease(id);
        SeatNotificationDeliveryClaim third = claimDelivery(id);

        subscriptionService.unsubscribe(subscriptionId);

        assertThat(deliveryStateService.startAttempt(third)).isNull();
        var sent = new SeatDeliveryAttempt("빈자리", "발송 완료", List.of(), null, false);
        assertThat(deliveryStateService.settleAttempt(first, owner, sent, null, 5).settled()).isTrue();
        assertThat(deliveryStateService.settleAttempt(first, owner, sent, null, 5).settled()).isFalse();
        var failure = new SeatDeliveryAttempt(null, null, List.of(), new IllegalStateException(), false);
        assertThat(deliveryStateService.settleAttempt(second, owner, failure, UNEXPECTED_FAILURE, 5).cancelled()).isTrue();
        assertThat(deliveryStateService.settleAttempt(second, owner, failure, UNEXPECTED_FAILURE, 5).settled()).isFalse();
        assertThat(deliveryStateService.settleAttempt(third, owner, sent, null, 5).settled()).isFalse();

        assertThat(status(id)).isEqualTo(CANCELLED.name());
        assertThat(jdbc.queryForObject("select attempts from seat_notification_deliveries where id = ?", Integer.class, id))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select last_error from seat_notification_deliveries where id = ?", String.class, id))
                .isEqualTo(UNEXPECTED_FAILURE);
        assertThat(jdbc.queryForObject("select count(*) from notification_histories where course_key = ?", Long.class, course))
                .isEqualTo(1L);
        assertThat(deliveryStateService.claimReadyDeliveries(100)).extracting(SeatNotificationDeliveryClaim::deliveryId)
                .doesNotContain(id);
    }

    private SeatNotificationDeliveryClaim claimDelivery(Long id) {
        return deliveryStateService.claimReadyDeliveries(100).stream()
                .filter(candidate -> candidate.deliveryId().equals(id)).findFirst().orElseThrow();
    }

    private void expireLease(Long id) {
        jdbc.update("update seat_notification_deliveries set locked_until = '2000-01-01' where id = ?", id);
    }

    @Test
    @WithMockUser(username = RACING_OWNER)
    @DisplayName("수신자 조회 뒤 해제가 먼저 커밋되면 알림 작업을 뒤늦게 만들지 않는다")
    void unsubscribeAfterRecipientSnapshotPreventsMaterialization() throws Exception {
        String course = "racing-course";
        Long owner = createUser(RACING_OWNER, true);
        Long subscriptionId = subscribeUser(owner, course);
        Long otherOwner = createUser("racing-other@example.invalid", true);
        subscribeUser(otherOwner, course);
        Long event = saveOutbox(course, "수신자 재확인");
        CountDownLatch selected = new CountDownLatch(1);
        CountDownLatch unsubscribed = new CountDownLatch(1);
        AtomicBoolean first = new AtomicBoolean(true);
        doAnswer(invocation -> {
            Object candidates = invocation.callRealMethod();
            if (first.getAndSet(false)) {
                selected.countDown();
                assertThat(unsubscribed.await(10, TimeUnit.SECONDS)).isTrue();
            }
            return candidates;
        }).when(subscriptionQuery).findActiveRecipientIdsByOutboxId(List.of(event));

        try (var executor = Executors.newSingleThreadExecutor()) {
            var materialized = executor.submit(processor::materializePendingOutboxes);
            try {
                assertThat(selected.await(10, TimeUnit.SECONDS)).isTrue();
                subscriptionService.unsubscribe(subscriptionId);
            } finally {
                unsubscribed.countDown();
            }
            materialized.get(10, TimeUnit.SECONDS);
        }

        assertThat(jdbc.queryForList("select user_id from seat_notification_deliveries where outbox_id = ?", Long.class, event))
                .containsExactly(otherOwner);
        assertThat(jdbc.queryForList("select user_id from seat_inbox_items where outbox_id = ?", Long.class, event))
                .containsExactly(otherOwner);
    }

    private Long createUser(String email, boolean emailEnabled) {
        return users.save(User.builder().name("알림함 사용자").email(email).role(Role.USER)
                .emailEnabled(emailEnabled).build()).getId();
    }

    private Long subscribeUser(Long userId, String courseKey) {
        return subscriptions.save(Subscription.builder().userId(userId).courseKey(courseKey).isActive(true).build()).getId();
    }

    private Long deliveryId(Long outboxId, Long userId) {
        return jdbc.queryForObject("select id from seat_notification_deliveries where outbox_id = ? and user_id = ?",
                Long.class, outboxId, userId);
    }

    private String status(Long id) {
        return jdbc.queryForObject("select status from seat_notification_deliveries where id = ?", String.class, id);
    }

    private Long subscribe(String email, String courseKey) {
        Long userId = createUser(email, false);
        subscribeUser(userId, courseKey);
        return userId;
    }

    private Long saveOutbox(String courseKey, String courseName) {
        return outboxes.save(SeatNotificationOutbox.builder()
                .courseKey(courseKey).courseName(courseName).previousSeats(0).currentSeats(1).build()).getId();
    }

    @TestConfiguration
    static class TestConfig {

        @Bean
        NotificationProperties notificationProperties() {
            return new NotificationProperties(true, false, true);
        }

        @Bean
        SimpleMeterRegistry meterRegistry() {
            return new SimpleMeterRegistry();
        }
    }
}
