package bhoon.sugang_helper.e2e;

import static bhoon.sugang_helper.e2e.ModulithE2EFixture.COURSE_KEY;
import static bhoon.sugang_helper.e2e.ModulithE2EFixture.EMAIL;
import static bhoon.sugang_helper.e2e.ModulithE2EFixture.INBOX_OCCURRED_AT;
import static bhoon.sugang_helper.e2e.ModulithE2EFixture.OTHER_EMAIL;
import static bhoon.sugang_helper.e2e.ModulithE2EFixture.PREFIX;

import bhoon.sugang_helper.academic.course.dto.external.ParsedCourse;
import bhoon.sugang_helper.academic.course.entity.Course;
import bhoon.sugang_helper.academic.course.repository.CourseRepository;
import bhoon.sugang_helper.academic.crawling.service.CourseCrawlCompletionService;
import bhoon.sugang_helper.academic.events.SeatOpenedEvent;
import bhoon.sugang_helper.identity.auth.service.SessionPrincipal;
import bhoon.sugang_helper.identity.events.UserWithdrawnEvent;
import bhoon.sugang_helper.identity.user.entity.User;
import bhoon.sugang_helper.identity.user.entity.UserDevice;
import bhoon.sugang_helper.identity.user.enums.Role;
import bhoon.sugang_helper.identity.user.repository.UserDeviceRepository;
import bhoon.sugang_helper.identity.user.repository.UserRepository;
import bhoon.sugang_helper.identity.user.service.UserService;
import bhoon.sugang_helper.planning.wishlist.entity.Wishlist;
import bhoon.sugang_helper.planning.wishlist.repository.WishlistRepository;
import bhoon.sugang_helper.seatalert.api.NotificationChannel;
import bhoon.sugang_helper.seatalert.notification.service.InboxChannelDeliveryWorker;
import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationDelivery;
import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationOutbox;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationDeliveryRepository;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationOutboxRepository;
import bhoon.sugang_helper.seatalert.notification.service.SeatNotificationDeliveryStateService;
import bhoon.sugang_helper.seatalert.notification.service.SeatNotificationOutboxProcessor;
import bhoon.sugang_helper.seatalert.subscription.entity.Subscription;
import bhoon.sugang_helper.seatalert.subscription.repository.SubscriptionRepository;
import bhoon.sugang_helper.support.feedback.entity.Feedback;
import bhoon.sugang_helper.support.feedback.enums.FeedbackType;
import bhoon.sugang_helper.support.feedback.repository.FeedbackRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@TestComponent
@RestController
@RequestMapping(PREFIX)
@SuppressWarnings("PMD.AvoidDuplicateLiterals")
class ModulithE2EFixtureController {

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private CourseRepository courses;
    @Autowired private UserRepository users;
    @Autowired private UserDeviceRepository devices;
    @Autowired private SubscriptionRepository subscriptions;
    @Autowired private WishlistRepository wishlists;
    @Autowired private SeatNotificationOutboxRepository outboxes;
    @Autowired private SeatNotificationDeliveryRepository deliveries;
    @Autowired private SeatNotificationOutboxProcessor processor;
    @Autowired private SeatNotificationDeliveryStateService deliveryStateService;
    @Autowired private InboxChannelDeliveryWorker inboxDeliveryWorker;
    @Autowired private FeedbackRepository feedback;
    @Autowired private CourseCrawlCompletionService completion;
    @Autowired private UserService userService;
    @Autowired private ApplicationEventPublisher events;
    @Autowired private PlatformTransactionManager transactions;

    @PostMapping("/reset")
    void reset() throws Exception {
        try (var connection = dataSource.getConnection()) {
            if (!connection.getMetaData().getURL().startsWith("jdbc:h2:mem:modulith-e2e")) {
                throw new IllegalStateException("Fixture requires its isolated in-memory database");
            }
        }
        for (String table : List.of("inbox_channel_deliveries", "seat_inbox_items", "seat_notification_deliveries",
                "admin_action_logs", "seat_notification_outbox",
                "course_seat_histories", "crawler_term_successes", "crawler_status",
                "subscriptions", "wishlists", "user_devices", "feedback_replies", "feedbacks",
                "announcements", "users", "courses")) {
            jdbc.update("DELETE FROM " + table);
        }
        courses.saveAndFlush(Course.builder().courseKey(COURSE_KEY).name("격리 강의").professor("격리 교수")
                .subjectCode("E2E101").classNumber("01").capacity(60).current(60)
                .academicYear("2026").semester("U211600010").build());
        User user = users.saveAndFlush(User.builder().name("격리 사용자").email(EMAIL).role(Role.USER).build());
        devices.saveAndFlush(UserDevice.builder().userId(user.getId()).token("https://example.invalid/e2e")
                .p256dh("isolated-key").auth("isolated-auth").build());
        subscriptions.saveAndFlush(Subscription.builder().userId(user.getId()).courseKey(COURSE_KEY)
                .isActive(true).build());
        feedback.saveAndFlush(Feedback.builder().userId(user.getId()).type(FeedbackType.BUG)
                .title("격리 문의").content("격리 본문").build());
    }

    @PostMapping("/login")
    void login(HttpServletRequest request, HttpServletResponse response,
               @RequestParam(defaultValue = "false") boolean admin,
               @RequestParam(defaultValue = "false") boolean other) {
        User user = other ? users.findByEmail(OTHER_EMAIL).orElseThrow() : requireLoginUser(admin);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new SessionPrincipal(user.getId(), user.getEmail()).authentication(user.getRole().getKey()));
        new HttpSessionSecurityContextRepository().saveContext(context, request, response);
    }

    private User requireLoginUser(boolean admin) {
        if (admin) {
            return users.findByEmail("admin@example.invalid").orElseGet(() ->
                    users.saveAndFlush(User.builder().name("격리 관리자")
                            .email("admin@example.invalid").role(Role.ADMIN).build()));
        }
        return users.findByEmail(EMAIL).orElseThrow();
    }

    @PostMapping("/enable-email")
    void enableEmail() {
        User user = users.findByEmail(EMAIL).orElseThrow();
        user.updateSettings(EMAIL, true, false, false);
        users.saveAndFlush(user);
    }

    @PostMapping("/dispatch")
    Map<String, Integer> dispatch() {
        processor.materializePendingOutboxes();
        var claims = deliveryStateService.claimReadyDeliveries();
        claims.forEach(processor::processDelivery);
        return Map.of("claimed", claims.size());
    }

    @PostMapping("/dispatch-inbox")
    void dispatchInbox() {
        inboxDeliveryWorker.processReadyDeliveries();
    }

    @PostMapping("/seed-inbox")
    void seedInbox(@RequestParam int events) {
        User other = users.saveAndFlush(User.builder().name("다른 알림함 사용자")
                .email(OTHER_EMAIL).role(Role.USER).build());
        subscriptions.saveAndFlush(Subscription.builder().userId(other.getId()).courseKey(COURSE_KEY)
                .isActive(true).build());
        for (int event = 0; event < events; event++) {
            String name = event == 0 ? "SQL%_! 분석" : "SQLXYZ! 분석 " + event;
            jdbc.update("""
                    insert into seat_notification_outbox
                        (course_key, course_name, previous_seats, current_seats, status, version, created_at)
                    values (?, ?, 0, 1, 'PENDING', 0, ?)
                    """, COURSE_KEY, name, LocalDateTime.parse(INBOX_OCCURRED_AT));
        }
    }

    @PostMapping("/seed-inbox-views")
    void seedInboxViews() {
        Long userId = users.findByEmail(EMAIL).orElseThrow().getId();
        LocalDateTime occurredAt = LocalDateTime.parse(INBOX_OCCURRED_AT).plusDays(1);
        for (String type : List.of("FEEDBACK_REPLY", "DELIVERY_FAILED", "DEVICE_REREGISTRATION", "ANNOUNCEMENT")) {
            jdbc.update("""
                    insert into seat_inbox_items (user_id, type, title, available, occurred_at)
                    values (?, ?, ?, true, ?)
                    """, userId, type, type, occurredAt);
        }
        jdbc.update("""
                insert into seat_inbox_items (user_id, type, title, available, occurred_at, deleted_at)
                values (?, 'DELIVERY_FAILED', '삭제된 알림', true, ?, ?)
                """, userId, occurredAt, occurredAt);
    }

    @PostMapping("/seed-dead-letter")
    Map<String, Long> seedDeadLetter() {
        SeatNotificationOutbox event = SeatNotificationOutbox.from(
                new SeatOpenedEvent(COURSE_KEY, "격리 강의", "격리 교수", 0, 1));
        event.markDeadLettered();
        outboxes.saveAndFlush(event);
        SeatNotificationDelivery delivery = SeatNotificationDelivery.builder().outbox(event)
                .userId(users.findByEmail(EMAIL).orElseThrow().getId()).channel(NotificationChannel.EMAIL).build();
        delivery.markFailure("ISOLATED_FAILURE", 1, LocalDateTime.now(), LocalDateTime.now());
        return Map.of("deliveryId", deliveries.saveAndFlush(delivery).getId());
    }

    @PostMapping("/seed-search")
    void seedSearch() {
        Course second = courses.saveAndFlush(searchCourse("modulith-course-b", 20));
        Course third = courses.saveAndFlush(searchCourse("modulith-course-c", 30));
        User primary = users.findByEmail(EMAIL).orElseThrow();
        User other = users.saveAndFlush(User.builder().name("격리 사용자 2")
                .email("other2@example.invalid").role(Role.USER).build());
        User last = users.saveAndFlush(User.builder().name("격리 사용자 3")
                .email("other3@example.invalid").role(Role.USER).build());
        wishlists.saveAndFlush(Wishlist.builder().userId(primary.getId()).courseKey(second.getCourseKey()).build());
        wishlists.saveAndFlush(Wishlist.builder().userId(other.getId()).courseKey(second.getCourseKey()).build());
        wishlists.saveAndFlush(Wishlist.builder().userId(other.getId()).courseKey(third.getCourseKey()).build());
        wishlists.saveAndFlush(Wishlist.builder().userId(last.getId()).courseKey(third.getCourseKey()).build());
    }

    private Course searchCourse(String key, int current) {
        return Course.builder().courseKey(key).name("격리 검색 강의").professor("격리 교수")
                .subjectCode("E2E101").classNumber("01").capacity(60).current(current)
                .academicYear("2026").semester("U211600010").build();
    }

    @PostMapping("/crawl")
    void crawl() {
        completion.complete("2026", "U211600010", List.of(parsed(COURSE_KEY)));
    }

    @PostMapping("/withdraw")
    void withdraw() {
        SecurityContext original = SecurityContextHolder.getContext();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(EMAIL, "unused", List.of()));
        SecurityContextHolder.setContext(context);
        try {
            withdrawUser();
        } finally {
            SecurityContextHolder.setContext(original);
        }
    }

    private void withdrawUser() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            userService.withdraw();
            throw new IllegalStateException("forced isolated withdrawal rollback");
        });
    }

    @PostMapping("/outside")
    void outside(@RequestParam String event) {
        if ("seat".equals(event)) {
            events.publishEvent(new SeatOpenedEvent(COURSE_KEY, "격리 강의", "격리 교수", 0, 1));
            return;
        }
        events.publishEvent(new UserWithdrawnEvent(users.findByEmail(EMAIL).orElseThrow().getId()));
    }

    @GetMapping("/state")
    Map<String, Object> state() {
        return Map.ofEntries(
                Map.entry("courses", count("SELECT COUNT(*) FROM courses")),
                Map.entry("current", count("SELECT current FROM courses WHERE course_key='modulith-e2e-course'")),
                Map.entry("history", count("SELECT COUNT(*) FROM course_seat_histories")),
                Map.entry("outbox", count("SELECT COUNT(*) FROM seat_notification_outbox")),
                Map.entry("termSuccess", count("SELECT COUNT(*) FROM crawler_term_successes"
                        + " WHERE term_key = '2026:U211600010'")),
                Map.entry("success", count("SELECT COUNT(*) FROM crawler_status WHERE last_success_at IS NOT NULL")),
                Map.entry("withdrawn", count("SELECT COUNT(*) FROM users WHERE deleted_at IS NOT NULL")),
                Map.entry("activeSubscriptions", count("SELECT COUNT(*) FROM subscriptions WHERE is_active=TRUE")),
                Map.entry("activeFeedback", count("SELECT COUNT(*) FROM feedbacks WHERE deleted_at IS NULL")),
                Map.entry("devices", count("SELECT COUNT(*) FROM user_devices")),
                Map.entry("activeInbox", count("SELECT COUNT(*) FROM seat_inbox_items WHERE deleted_at IS NULL")),
                Map.entry("retryDeliveries", count("SELECT COUNT(*) FROM seat_notification_deliveries "
                        + "WHERE status='PENDING' AND attempts=1")),
                Map.entry("pendingDeliveries", count("SELECT COUNT(*) FROM seat_notification_deliveries "
                        + "WHERE status='PENDING'")),
                Map.entry("deadLetters", count("SELECT COUNT(*) FROM seat_notification_deliveries WHERE status='DLQ'")),
                Map.entry("audit", count("SELECT COUNT(*) FROM admin_action_logs")));
    }

    private long count(String query) {
        return jdbc.queryForObject(query, Long.class);
    }

    private ParsedCourse parsed(String key) {
        return new ParsedCourse(key, "E2E101", null, "격리 강의", "01", "격리 교수", 60, 59,
                null, "2026", "U211600010", null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, List.of());
    }
}
