package bhoon.sugang_helper.planning.timetable.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import bhoon.sugang_helper.academic.api.catalog.CourseCatalog;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.common.config.TestContainerFixtures;
import bhoon.sugang_helper.identity.user.entity.User;
import bhoon.sugang_helper.identity.user.enums.Role;
import bhoon.sugang_helper.identity.user.repository.UserRepository;
import bhoon.sugang_helper.identity.user.service.UserIdentityQueryService;
import bhoon.sugang_helper.identity.user.service.UserOAuthAccountService;
import bhoon.sugang_helper.planning.timetable.dto.request.TimetableRequest;
import jakarta.persistence.EntityManager;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.concurrent.DelegatingSecurityContextExecutorService;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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
@Import({TimetableService.class, UserIdentityQueryService.class, UserOAuthAccountService.class})
@MockitoBean(types = CourseCatalog.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@WithMockUser(username = TimetableUserInvariantMySqlTest.OWNER_EMAIL)
class TimetableUserInvariantMySqlTest {

    static final String OWNER_EMAIL = "timetable-user-invariants@example.invalid";
    private static final String EXISTING_PRIMARY = "기존 대표";
    private static final String SUCCESSOR_NAME = "승계할 시간표";
    private static final String WAITING_TIMETABLE = "대기한 시간표";
    private static final String OTHER_EMAIL = "timetable-independent-user@example.invalid";
    private static final int TIMETABLE_LIMIT = 10;
    private static final int REQUEST_TIMEOUT_SECONDS = 15;
    private static final int REQUESTS_PER_ROUND = 12;
    private static final int CONTENTION_ROUNDS = 10;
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
    static final MySQLContainer<?> MYSQL = TestContainerFixtures.mysql()
            .withEnv("MYSQL_ROOT_HOST", "%")
            .withUrlParam("connectTimeout", "5000")
            .withUrlParam("socketTimeout", "30000")
            .withCommand("--performance-schema=ON", "--innodb-lock-wait-timeout=20");

    @Autowired private TimetableService timetableService;
    @Autowired private UserOAuthAccountService accountService;
    @Autowired private UserRepository userRepository;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    private Long ownerId;

    @DynamicPropertySource
    static void dataSource(DynamicPropertyRegistry properties) {
        TestContainerFixtures.registerMySql(properties, MYSQL);
    }

    @BeforeEach
    void prepareOwner() {
        ownerId = saveUserIfMissing(OWNER_EMAIL);
        jdbc.update("delete from timetables where user_id = ?", ownerId);
    }

    @Test
    @DisplayName("시간표가 9개일 때 동시 생성 요청은 사용자 잠금 후 하나만 성공한다")
    void onlyOneConcurrentCreateCanFillTheLastSlot() throws Exception {
        createNineTimetables();

        Optional<ErrorCode> second = contend(() -> create("첫 생성", true),
                () -> create("두 번째 생성", true), false);

        assertThat(second).contains(ErrorCode.MAX_TIMETABLE_LIMIT_EXCEEDED);
        assertThat(timetableNames(ownerId)).hasSize(TIMETABLE_LIMIT).contains("첫 생성").doesNotContain("두 번째 생성");
        assertThat(primaryNames(ownerId)).containsExactly("첫 생성");
    }

    @Test
    @DisplayName("시간표가 8개일 때 동시 대표 생성은 둘 다 성공하고 마지막 시간표만 대표가 된다")
    void concurrentPrimaryCreationsBothSucceedWhenSlotsRemain() throws Exception {
        create(EXISTING_PRIMARY, true);
        for (int index = 1; index < TIMETABLE_LIMIT - 2; index++) {
            create("기존 시간표-" + index, false);
        }

        Optional<ErrorCode> outcome = contend(() -> create("첫 대표 생성", true),
                () -> create("마지막 대표 생성", true), false);

        assertThat(outcome).isEmpty();
        assertThat(timetableNames(ownerId)).hasSize(TIMETABLE_LIMIT)
                .contains("첫 대표 생성", "마지막 대표 생성");
        assertThat(primaryNames(ownerId)).containsExactly("마지막 대표 생성");
    }

    @Test
    @DisplayName("12건의 동시 생성 요청을 10회 반복해도 사용자별 시간표는 10개를 넘지 않는다")
    void concurrentCreatesNeverExceedTheLimit() throws Exception {
        createNineTimetables();
        ExecutorService executor = securityAwareExecutor(REQUESTS_PER_ROUND);
        try {
            for (int round = 0; round < CONTENTION_ROUNDS; round++) {
                assertBurstFillsExactlyOneSlot(executor);
                assertThat(jdbc.update("delete from timetables where user_id = ? and name like ?",
                        ownerId, "동시 생성-%")).isEqualTo(1);
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("동시 대표 변경은 사용자 단위로 직렬화되어 마지막 요청만 대표가 된다")
    void concurrentPrimaryChangesSerialize() throws Exception {
        create("초기 대표", true);
        Long first = create("첫 대표", false);
        Long second = create("마지막 대표", false);

        Optional<ErrorCode> outcome = contend(() -> timetableService.setPrimary(first),
                () -> timetableService.setPrimary(second), false);

        assertThat(outcome).isEmpty();
        assertThat(timetableNames(ownerId)).hasSize(3);
        assertThat(primaryNames(ownerId)).containsExactly("마지막 대표");
    }

    @Test
    @DisplayName("대표 삭제와 대표 생성이 겹쳐도 기존 대표 해제와 승계 후 새 대표만 남는다")
    void primaryDeletionAndCreationSerialize() throws Exception {
        Long oldPrimary = create(EXISTING_PRIMARY, true);
        create(SUCCESSOR_NAME, false);

        Optional<ErrorCode> outcome = contend(() -> timetableService.deleteTimetable(oldPrimary),
                () -> create("새 대표", true), false);

        assertThat(outcome).isEmpty();
        assertThat(timetableNames(ownerId)).containsExactlyInAnyOrder(SUCCESSOR_NAME, "새 대표");
        assertThat(primaryNames(ownerId)).containsExactly("새 대표");
    }

    @Test
    @DisplayName("일반 시간표 생성 중 유일한 대표 삭제가 대기하면 생성된 시간표가 대표를 승계한다")
    void creationBeforePrimaryDeletionPromotesNewTimetable() throws Exception {
        Long oldPrimary = create(EXISTING_PRIMARY, true);

        Optional<ErrorCode> outcome = contend(() -> create(SUCCESSOR_NAME, false),
                () -> timetableService.deleteTimetable(oldPrimary), false);

        assertThat(outcome).isEmpty();
        assertThat(timetableNames(ownerId)).containsExactly(SUCCESSOR_NAME);
        assertThat(primaryNames(ownerId)).containsExactly(SUCCESSOR_NAME);
    }

    @Test
    @DisplayName("대표 삭제와 기존 시간표 대표 변경이 겹쳐도 지정한 기존 시간표만 대표가 된다")
    void primaryDeletionAndExistingPrimaryChangeSerialize() throws Exception {
        Long oldPrimary = create(EXISTING_PRIMARY, true);
        create(SUCCESSOR_NAME, false);
        Long target = create("지정할 기존 시간표", false);

        Optional<ErrorCode> outcome = contend(() -> timetableService.deleteTimetable(oldPrimary),
                () -> timetableService.setPrimary(target), false);

        assertThat(outcome).isEmpty();
        assertThat(timetableNames(ownerId)).containsExactlyInAnyOrder(SUCCESSOR_NAME, "지정할 기존 시간표");
        assertThat(primaryNames(ownerId)).containsExactly("지정할 기존 시간표");
    }

    @Test
    @DisplayName("대표 변경이 롤백되면 이전 대표가 복원되고 대기 중인 일반 시간표 생성은 성공한다")
    void primaryChangeRollbackPreservesPreviousPrimary() throws Exception {
        create(EXISTING_PRIMARY, true);
        Long target = create("롤백할 대표 변경", false);

        Optional<ErrorCode> outcome = contend(() -> timetableService.setPrimary(target),
                () -> create(WAITING_TIMETABLE, false), true);

        assertThat(outcome).isEmpty();
        assertThat(timetableNames(ownerId))
                .containsExactlyInAnyOrder(EXISTING_PRIMARY, "롤백할 대표 변경", WAITING_TIMETABLE);
        assertThat(primaryNames(ownerId)).containsExactly(EXISTING_PRIMARY);
    }

    @Test
    @DisplayName("대표 생성이 롤백되면 기존 대표가 복원되고 대기 요청이 마지막 자리를 사용한다")
    void rollbackAllowsWaitingCreationAndPreservesPreviousPrimary() throws Exception {
        createNineTimetables();

        Optional<ErrorCode> outcome = contend(() -> create("롤백할 대표", true),
                () -> create(WAITING_TIMETABLE, false), true);

        assertThat(outcome).isEmpty();
        assertThat(timetableNames(ownerId)).hasSize(TIMETABLE_LIMIT)
                .contains(WAITING_TIMETABLE).doesNotContain("롤백할 대표");
        assertThat(primaryNames(ownerId)).containsExactly(EXISTING_PRIMARY);
    }

    @Test
    @DisplayName("한 사용자의 생성이 커밋을 기다려도 다른 사용자는 독립적으로 시간표를 생성한다")
    void differentUserCanCreateWhileFirstUserIsLocked() throws Exception {
        Long otherId = saveUserIfMissing(OTHER_EMAIL);
        CountDownLatch firstWritten = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        ExecutorService executor = securityAwareExecutor(2);

        try {
            var first = executor.submit(() -> holdMutation(() -> create("잠근 시간표", false),
                    firstWritten, releaseFirst, false));
            assertThat(firstWritten.await(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();

            var second = executor.submit(() -> {
                var context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(new UsernamePasswordAuthenticationToken(OTHER_EMAIL, null, List.of()));
                SecurityContextHolder.setContext(context);
                return create("독립 시간표", false);
            });

            assertThat(second.get(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isPositive();
            assertThat(timetableNames(otherId)).containsExactly("독립 시간표");
            assertThat(timetableNames(ownerId)).isEmpty();
            releaseFirst.countDown();
            first.get(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            releaseFirst.countDown();
            executor.shutdownNow();
        }

        assertThat(timetableNames(ownerId)).containsExactly("잠근 시간표");
    }

    @Test
    @DisplayName("Flyway의 기존 유니크 제약은 사용자별 복수 대표를 DB에서 거절한다")
    void databaseRejectsMultiplePrimaryTimetables() {
        create("대표 없음", false);
        assertThat(primaryNames(ownerId)).isEmpty();
        create("대표", true);

        assertThatThrownBy(() -> jdbc.update(
                "insert into timetables (user_id, name, is_primary) values (?, ?, true)", ownerId, "중복 대표"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_timetable_primary_user");

        assertThat(primaryNames(ownerId)).containsExactly("대표");
    }

    @Test
    @DisplayName("신규 가입의 기본 대표 시간표는 실제 사용자 생성 트랜잭션과 함께 저장된다")
    void registrationCreatesSinglePrimaryAndRollsBackTogether() {
        String email = "timetable-registered@example.invalid";

        Long rolledBackUserId = readCommittedTransaction().execute(status -> {
            accountService.findOrCreate("https://example.invalid", "rollback", email, "가입 사용자");
            Long id = userRepository.findByEmail(email).orElseThrow().getId();
            assertThat(primaryNames(id)).containsExactly("기본 시간표");
            status.setRollbackOnly();
            return id;
        });

        assertThat(userRepository.findByEmail(email)).isEmpty();
        assertThat(timetableNames(rolledBackUserId)).isEmpty();

        accountService.findOrCreate("https://example.invalid", "commit", email, "가입 사용자");
        Long newUserId = userRepository.findByEmail(email).orElseThrow().getId();
        assertThat(timetableNames(newUserId)).containsExactly("기본 시간표");
        assertThat(primaryNames(newUserId)).containsExactly("기본 시간표");
    }

    private Optional<ErrorCode> contend(Runnable first, Runnable second, boolean rollbackFirst) throws Exception {
        CountDownLatch firstWritten = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        ExecutorService executor = securityAwareExecutor(2);
        try {
            var firstResult = executor.submit(() -> holdMutation(first, firstWritten, releaseFirst, rollbackFirst));
            assertThat(firstWritten.await(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
            var secondResult = executor.submit(() -> tryMutation(second));

            awaitUserLockWait(secondResult);
            releaseFirst.countDown();
            firstResult.get(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return secondResult.get(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            releaseFirst.countDown();
            executor.shutdownNow();
        }
    }

    private void holdMutation(Runnable action, CountDownLatch firstWritten, CountDownLatch releaseFirst,
                              boolean rollback) {
        readCommittedTransaction().executeWithoutResult(status -> {
            action.run();
            firstWritten.countDown();
            awaitRelease(releaseFirst);
            if (rollback) {
                entityManager.flush();
                status.setRollbackOnly();
            }
        });
    }

    private TransactionTemplate readCommittedTransaction() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return transaction;
    }

    private void awaitRelease(CountDownLatch release) {
        try {
            assertThat(release.await(REQUEST_TIMEOUT_SECONDS + 5L, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }

    private void awaitUserLockWait(Future<?> waitingMutation) throws SQLException, InterruptedException {
        try (var connection = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", MYSQL.getPassword());
                var statement = connection.prepareStatement(SELECT_USER_LOCK_WAIT)) {
            statement.setString(1, ownerId.toString());
            statement.setQueryTimeout(2);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(REQUEST_TIMEOUT_SECONDS);
            while (System.nanoTime() - deadline < 0) {
                assertThat(waitingMutation.isDone()).as("후속 요청은 사용자 행 잠금을 기다려야 한다").isFalse();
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

    private void assertBurstFillsExactlyOneSlot(ExecutorService executor) throws Exception {
        CountDownLatch ready = new CountDownLatch(REQUESTS_PER_ROUND);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Optional<ErrorCode>>> results = new ArrayList<>();
        try {
            for (int index = 0; index < REQUESTS_PER_ROUND; index++) {
                String name = "동시 생성-" + index;
                results.add(executor.submit(() -> {
                    ready.countDown();
                    assertThat(start.await(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
                    return tryMutation(() -> create(name, false));
                }));
            }
            assertThat(ready.await(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
        } finally {
            start.countDown();
        }
        List<Optional<ErrorCode>> outcomes = new ArrayList<>();
        for (var result : results) {
            outcomes.add(result.get(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS));
        }
        assertThat(outcomes).filteredOn(Optional::isEmpty).hasSize(1);
        assertThat(outcomes).filteredOn(Optional::isPresent).hasSize(REQUESTS_PER_ROUND - 1)
                .allSatisfy(error -> assertThat(error).contains(ErrorCode.MAX_TIMETABLE_LIMIT_EXCEEDED));
        assertThat(timetableNames(ownerId)).hasSize(TIMETABLE_LIMIT);
        assertThat(primaryNames(ownerId)).containsExactly(EXISTING_PRIMARY);
    }

    private Optional<ErrorCode> tryMutation(Runnable mutation) {
        try {
            mutation.run();
            return Optional.empty();
        } catch (CustomException exception) {
            return Optional.of(exception.getErrorCode());
        }
    }

    private ExecutorService securityAwareExecutor(int concurrency) {
        return new DelegatingSecurityContextExecutorService(Executors.newFixedThreadPool(concurrency));
    }

    private Long saveUserIfMissing(String email) {
        return userRepository.findByEmail(email)
                .orElseGet(() -> userRepository.save(User.builder().email(email).name("시간표 사용자").role(Role.USER)
                        .build())).getId();
    }

    private void createNineTimetables() {
        create(EXISTING_PRIMARY, true);
        for (int index = 1; index < TIMETABLE_LIMIT - 1; index++) {
            create("기존 시간표-" + index, false);
        }
    }

    private Long create(String name, boolean primary) {
        return timetableService.createTimetable(new TimetableRequest(name, primary)).getId();
    }

    private List<String> timetableNames(Long userId) {
        return jdbc.queryForList("select name from timetables where user_id = ?", String.class, userId);
    }

    private List<String> primaryNames(Long userId) {
        return jdbc.queryForList("select name from timetables where user_id = ? and is_primary = true",
                String.class, userId);
    }
}
