package bhoon.sugang_helper.seatalert.subscription.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

import bhoon.sugang_helper.academic.api.catalog.CourseCatalog;
import bhoon.sugang_helper.academic.api.catalog.CourseSummary;
import bhoon.sugang_helper.academic.api.catalog.TrackedSemester;
import bhoon.sugang_helper.academic.api.catalog.TrackedSemesterQuery;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.identity.auth.service.SessionInvalidator;
import bhoon.sugang_helper.identity.user.entity.User;
import bhoon.sugang_helper.identity.user.enums.Role;
import bhoon.sugang_helper.identity.user.repository.UserRepository;
import bhoon.sugang_helper.identity.user.service.EmailVerificationService;
import bhoon.sugang_helper.identity.user.service.UserIdentityQueryService;
import bhoon.sugang_helper.identity.user.service.UserNotificationQueryService;
import bhoon.sugang_helper.identity.user.service.UserService;
import bhoon.sugang_helper.seatalert.notification.service.SeatNotificationDeliveryStateService;
import bhoon.sugang_helper.seatalert.subscription.dto.request.SubscriptionRequest;
import bhoon.sugang_helper.seatalert.subscription.entity.Subscription;
import bhoon.sugang_helper.seatalert.subscription.repository.SubscriptionRepository;
import java.sql.DriverManager;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.concurrent.DelegatingSecurityContextCallable;
import org.springframework.security.concurrent.DelegatingSecurityContextExecutorService;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.support.WithMockUser;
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
    "spring.jpa.hibernate.ddl-auto=validate",
    "app.subscription.max-limit=3"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({SubscriptionService.class, UserIdentityQueryService.class, UserService.class,
    UserNotificationQueryService.class, SubscriptionAccountLifecycleService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@WithMockUser(username = SubscriptionLimitMySqlTest.OWNER_EMAIL)
class SubscriptionLimitMySqlTest {

    static final String OWNER_EMAIL = "subscription-limit@example.invalid";
    private static final String OTHER_EMAIL = "other-subscriber@example.invalid";
    private static final String FIRST_COURSE = "first-course";
    private static final String SECOND_COURSE = "second-course";
    private static final TrackedSemester TARGET = new TrackedSemester("2026", "U211600010");
    private static final int TIMEOUT_SECONDS = 10;
    private static final String SELECT_USER_LOCK_WAIT = """
            select exists (
                select 1
                from performance_schema.data_lock_waits w
                join performance_schema.data_locks l
                  on l.engine = w.engine and l.engine_lock_id = w.requesting_engine_lock_id
                where l.object_schema = database()
                  and l.object_name = 'users'
                  and l.index_name = 'PRIMARY'
                  and l.lock_type = 'RECORD'
                  and l.lock_data = ?
            )
            """;

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4")
            .withEnv("MYSQL_ROOT_HOST", "%")
            .withUrlParam("connectTimeout", "5000")
            .withUrlParam("socketTimeout", "20000")
            .withCommand("--performance-schema=ON", "--innodb-lock-wait-timeout=20");

    @Autowired private SubscriptionService subscriptionService;
    @Autowired private SubscriptionRepository subscriptionRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private UserService userService;
    @MockitoBean private CourseCatalog courseCatalog;
    @MockitoBean private TrackedSemesterQuery trackedSemesterQuery;
    @MockitoBean private EmailVerificationService emailVerificationService;
    @MockitoBean private SeatNotificationDeliveryStateService deliveryStateService;
    @MockitoBean private SessionInvalidator sessionInvalidator;

    private Long userId;
    private CountDownLatch firstCheckedLimit;
    private CountDownLatch releaseFirst;

    @DynamicPropertySource
    static void dataSource(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", MYSQL::getJdbcUrl);
        properties.add("spring.datasource.username", MYSQL::getUsername);
        properties.add("spring.datasource.password", MYSQL::getPassword);
        properties.add("spring.datasource.driver-class-name", MYSQL::getDriverClassName);
    }

    @BeforeEach
    void setUp() {
        subscriptionRepository.deleteAllInBatch();
        userId = userRepository.findByEmail(OWNER_EMAIL).orElseGet(() -> createUser(OWNER_EMAIL)).getId();
        firstCheckedLimit = new CountDownLatch(1);
        releaseFirst = new CountDownLatch(1);
        given(courseCatalog.findWithoutSchedulesByCourseKey(anyString())).willAnswer(invocation ->
                Optional.of(course(invocation.getArgument(0), TARGET.year())));
        given(trackedSemesterQuery.currentTarget()).willReturn(TARGET);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    @DisplayName("여러 강좌를 동시에 구독해도 남은 구독 한도를 넘지 않는다")
    void concurrentDifferentCoursesRespectRemainingSlots(int existingCount) throws Exception {
        seedSubscriptions(existingCount);

        var secondError = existingCount == 2
                ? Optional.of(ErrorCode.MAX_SUBSCRIPTION_LIMIT_EXCEEDED) : Optional.<ErrorCode>empty();
        assertThat(runConcurrentSubscriptions(SECOND_COURSE, TARGET))
                .containsExactly(Optional.empty(), secondError);
        assertThat(subscriptionRepository.countByUserIdAndIsActiveTrue(userId)).isEqualTo(3);
    }

    @Test
    @DisplayName("한도에 도달해도 중복 구독 오류가 우선한다")
    void duplicateKeepsPrecedenceOverLimit() throws Exception {
        seedSubscriptions(2);

        assertThat(runConcurrentSubscriptions(FIRST_COURSE, TARGET))
                .containsExactly(Optional.empty(), Optional.of(ErrorCode.SUBSCRIPTION_ALREADY_EXISTS));
        assertThat(subscriptionRepository.countByUserIdAndIsActiveTrue(userId)).isEqualTo(3);
    }

    @Test
    @DisplayName("먼저 실행한 요청이 롤백되면 대기하던 요청이 마지막 구독 자리를 사용한다")
    void waiterFillsLastSlotAfterFirstRequestRollsBack() throws Exception {
        seedSubscriptions(2);

        assertThat(runConcurrentSubscriptions(SECOND_COURSE, new TrackedSemester("2025", TARGET.semesterCode())))
                .containsExactly(Optional.of(ErrorCode.INVALID_INPUT), Optional.empty());
        assertThat(subscriptionRepository.countByUserIdAndIsActiveTrue(userId)).isEqualTo(3);
        assertThat(subscriptionRepository.findByUserIdAndCourseKey(userId, FIRST_COURSE)).isEmpty();
        assertThat(subscriptionRepository.findByUserIdAndCourseKey(userId, SECOND_COURSE)).isPresent();
    }

    @Test
    @WithMockUser(username = OTHER_EMAIL)
    @DisplayName("다른 사용자는 기존 사용자 잠금과 무관하게 구독할 수 있다")
    void anotherUserCanSubscribeWhileOwnerIsLocked() throws Exception {
        Long otherUserId = createUser(OTHER_EMAIL).getId();
        pauseFirstRequest(TARGET);

        try (var otherExecutor = new DelegatingSecurityContextExecutorService(Executors.newSingleThreadExecutor());
                var ownerExecutor = Executors.newSingleThreadExecutor()) {
            var first = ownerExecutor.submit(() -> subscribeAsOwner(FIRST_COURSE));
            try {
                assertThat(firstCheckedLimit.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
                var other = otherExecutor.submit(() -> subscribe(SECOND_COURSE));
                assertThat(other.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isEmpty();
                assertThat(subscriptionRepository.countByUserIdAndIsActiveTrue(otherUserId)).isEqualTo(1);
            } finally {
                releaseFirst.countDown();
            }
            assertThat(first.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isEmpty();
        }
    }

    @Test
    @DisplayName("사용자 잠금을 기다리는 동안 확정된 구독도 탈퇴 시 취소된다")
    void withdrawalCancelsSubscriptionCommittedWhileWaitingForTheUserLock() throws Exception {
        pauseFirstRequest(TARGET);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var secured = new DelegatingSecurityContextExecutorService(executor);
            var first = secured.submit(() -> subscribe(FIRST_COURSE));
            try {
                assertThat(firstCheckedLimit.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
                var withdrawal = secured.submit(userService::withdraw);
                awaitUserLockWait(withdrawal);
                releaseFirst.countDown();

                assertThat(first.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isEmpty();
                withdrawal.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } finally {
                releaseFirst.countDown();
            }
        }

        assertThat(subscriptionRepository.findByUserIdAndCourseKey(userId, FIRST_COURSE)).isPresent();
        assertThat(subscriptionRepository.countByUserIdAndIsActiveTrue(userId)).isZero();
    }

    private List<Optional<ErrorCode>> runConcurrentSubscriptions(String secondCourse,
            TrackedSemester firstTarget) throws Exception {
        pauseFirstRequest(firstTarget);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var secured = new DelegatingSecurityContextExecutorService(executor);
            var first = secured.submit(() -> subscribe(FIRST_COURSE));
            try {
                assertThat(firstCheckedLimit.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
                var second = secured.submit(() -> subscribe(secondCourse));
                awaitUserLockWait(second);
                releaseFirst.countDown();
                return List.of(first.get(TIMEOUT_SECONDS, TimeUnit.SECONDS),
                        second.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            } finally {
                releaseFirst.countDown();
            }
        }
    }

    private void pauseFirstRequest(TrackedSemester firstTarget) {
        given(trackedSemesterQuery.currentTarget()).willAnswer(invocation -> {
            firstCheckedLimit.countDown();
            assertThat(releaseFirst.await(25, TimeUnit.SECONDS)).isTrue();
            return firstTarget;
        }).willReturn(TARGET);
    }

    private void awaitUserLockWait(Future<?> waitingRequest) throws Exception {
        try (var connection = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", MYSQL.getPassword());
                var statement = connection.prepareStatement(SELECT_USER_LOCK_WAIT)) {
            statement.setString(1, userId.toString());
            statement.setQueryTimeout(2);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
            while (System.nanoTime() - deadline < 0) {
                assertThat(waitingRequest.isDone()).as("요청이 사용자 행 잠금을 기다려야 한다").isFalse();
                try (var result = statement.executeQuery()) {
                    if (result.next() && result.getBoolean(1)) {
                        return;
                    }
                }
                TimeUnit.MILLISECONDS.sleep(25);
            }
            throw new AssertionError("사용자 행 잠금 대기를 확인하지 못했다");
        }
    }

    private Optional<ErrorCode> subscribe(String courseKey) {
        try {
            subscriptionService.subscribe(new SubscriptionRequest(courseKey));
            return Optional.empty();
        } catch (CustomException exception) {
            return Optional.of(exception.getErrorCode());
        }
    }

    private Optional<ErrorCode> subscribeAsOwner(String courseKey) throws Exception {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(OWNER_EMAIL, null, List.of()));
        return new DelegatingSecurityContextCallable<>(
                () -> subscribe(courseKey), context).call();
    }

    private void seedSubscriptions(int count) {
        for (int index = 0; index < count; index++) {
            subscriptionRepository.save(Subscription.builder()
                    .userId(userId).courseKey("existing-" + index).isActive(true).build());
        }
    }

    private User createUser(String email) {
        return userRepository.save(User.builder().email(email).name("구독 사용자").role(Role.USER).build());
    }

    private CourseSummary course(String courseKey, String year) {
        return new CourseSummary(courseKey, courseKey, "1", "강의", "교수", 30, 20,
                year, TARGET.semesterCode(), null, null, null, null, null);
    }
}
