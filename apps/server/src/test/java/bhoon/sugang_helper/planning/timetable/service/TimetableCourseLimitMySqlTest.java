package bhoon.sugang_helper.planning.timetable.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

import bhoon.sugang_helper.academic.api.catalog.CourseCatalog;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.identity.user.entity.User;
import bhoon.sugang_helper.identity.user.enums.Role;
import bhoon.sugang_helper.identity.user.repository.UserRepository;
import bhoon.sugang_helper.identity.user.service.UserIdentityQueryService;
import bhoon.sugang_helper.planning.timetable.dto.request.TimetableRequest;
import bhoon.sugang_helper.planning.timetable.entity.Timetable;
import bhoon.sugang_helper.planning.timetable.repository.TimetableRepository;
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
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.concurrent.DelegatingSecurityContextExecutorService;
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
    "spring.jpa.hibernate.ddl-auto=validate"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TimetableService.class, UserIdentityQueryService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@WithMockUser(username = TimetableCourseLimitMySqlTest.OWNER_EMAIL)
class TimetableCourseLimitMySqlTest {

    static final String OWNER_EMAIL = "timetable-limit@example.invalid";
    private static final String FIRST_COURSE = "first-course";
    private static final String SECOND_COURSE = "second-course";
    private static final String SELECT_COURSE_KEYS =
            "select course_key from timetable_entries where timetable_id = ?";

    private static final int COURSE_LIMIT = 10;
    private static final int CONTENTION_ROUNDS = 20;
    private static final int REQUESTS_PER_ROUND = 12;
    private static final int REQUEST_TIMEOUT_SECONDS = 10;
    private static final String SELECT_TIMETABLE_LOCK_WAIT = """
            select exists (
                select 1
                from performance_schema.data_lock_waits w
                join performance_schema.data_locks l
                  on l.engine = w.engine and l.engine_lock_id = w.requesting_engine_lock_id
                where l.object_schema = database()
                  and l.object_name = 'timetables'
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
            .withCommand("--performance-schema=ON", "--innodb-lock-wait-timeout=15");

    @Autowired private TimetableService timetableService;
    @Autowired private UserRepository userRepository;
    @Autowired private TimetableRepository timetableRepository;
    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private CourseCatalog courseCatalog;

    @DynamicPropertySource
    static void dataSource(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", MYSQL::getJdbcUrl);
        properties.add("spring.datasource.username", MYSQL::getUsername);
        properties.add("spring.datasource.password", MYSQL::getPassword);
        properties.add("spring.datasource.driver-class-name", MYSQL::getDriverClassName);
    }

    @BeforeEach
    void createOwnerIfMissing() {
        if (userRepository.findByEmail(OWNER_EMAIL).isEmpty()) {
            userRepository.save(User.builder().email(OWNER_EMAIL).name("시간표 사용자").role(Role.USER).build());
        }
    }

    @Test
    @DisplayName("강좌 9개에서 동시에 추가해도 10번째 강좌만 저장된다")
    void onlyOneConcurrentAddCanFillTheLastSlot() throws Exception {
        Long timetableId = createTimetableWithCourses(COURSE_LIMIT - 1);

        AddResults results = addCoursesConcurrently(timetableId, SECOND_COURSE, true);

        assertThat(courseKeys(timetableId)).hasSize(COURSE_LIMIT).contains(FIRST_COURSE).doesNotContain(SECOND_COURSE);
        assertThat(results.first()).isEmpty();
        assertThat(results.second()).contains(ErrorCode.TIMETABLE_COURSE_LIMIT_EXCEEDED);
    }

    @Test
    @DisplayName("같은 강좌를 동시에 추가하면 기존 중복 오류로 거절한다")
    void rejectsDuplicateCourseAfterFirstAddCommits() throws Exception {
        Long timetableId = createTimetableWithCourses(0);

        AddResults results = addCoursesConcurrently(timetableId, FIRST_COURSE, true);

        assertThat(courseKeys(timetableId)).containsExactly(FIRST_COURSE);
        assertThat(results.first()).isEmpty();
        assertThat(results.second()).contains(ErrorCode.INVALID_INPUT);
    }

    @Test
    @DisplayName("먼저 시작한 요청이 실패하면 대기하던 요청이 마지막 자리를 사용한다")
    void waiterFillsLastSlotAfterFirstAddRollsBack() throws Exception {
        Long timetableId = createTimetableWithCourses(COURSE_LIMIT - 1);

        AddResults results = addCoursesConcurrently(timetableId, SECOND_COURSE, false);

        assertThat(courseKeys(timetableId)).hasSize(COURSE_LIMIT).contains(SECOND_COURSE).doesNotContain(FIRST_COURSE);
        assertThat(results.first()).contains(ErrorCode.NOT_FOUND);
        assertThat(results.second()).isEmpty();
    }

    @Test
    @DisplayName("한 시간표가 잠겨 있어도 같은 사용자의 다른 시간표에는 강좌를 추가할 수 있다")
    void differentTimetableCanCommitWhileTheFirstTimetableIsLocked() throws Exception {
        Long lockedTimetableId = createTimetableWithCourses(0);
        Long independentTimetableId = createTimetableWithCourses(0);
        CountDownLatch firstCheckedLimit = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        pauseFirstAddAfterLimitCheck(firstCheckedLimit, releaseFirst, true);
        given(courseCatalog.existsByCourseKey(SECOND_COURSE)).willReturn(true);

        ExecutorService executor = securityAwareExecutor(2);
        try {
            var firstAdd = executor.submit(() -> tryAddCourse(lockedTimetableId, FIRST_COURSE));
            assertThat(firstCheckedLimit.await(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
            var independentAdd = executor.submit(() -> tryAddCourse(independentTimetableId, SECOND_COURSE));

            assertThat(independentAdd.get(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isEmpty();
            assertThat(courseKeys(independentTimetableId)).containsExactly(SECOND_COURSE);
            assertThat(courseKeys(lockedTimetableId)).isEmpty();

            releaseFirst.countDown();
            assertThat(firstAdd.get(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isEmpty();
        } finally {
            releaseFirst.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("실제 DB에서 타인 소유 시간표와 없는 시간표를 구분한다")
    void preservesForbiddenAndNotFoundForRealTimetables() {
        User other = userRepository.save(User.builder().email("other-timetable@example.invalid")
                .name("다른 사용자").role(Role.USER).build());
        Long otherTimetableId = timetableRepository.save(Timetable.builder()
                .userId(other.getId()).name("다른 사용자 시간표").build()).getId();

        assertThat(tryAddCourse(otherTimetableId, FIRST_COURSE)).contains(ErrorCode.FORBIDDEN);
        assertThat(tryAddCourse(Long.MAX_VALUE, FIRST_COURSE)).contains(ErrorCode.NOT_FOUND);
        assertThat(courseKeys(otherTimetableId)).isEmpty();
    }

    @Test
    @DisplayName("12개 요청을 20회 동시에 보내도 매회 마지막 한 자리만 사용한다")
    void concurrentBurstsNeverExceedTheLimit() throws Exception {
        Long timetableId = createTimetableWithCourses(COURSE_LIMIT - 1);
        given(courseCatalog.existsByCourseKey(anyString())).willReturn(true);

        ExecutorService executor = securityAwareExecutor(REQUESTS_PER_ROUND);
        try {
            for (int round = 0; round < CONTENTION_ROUNDS; round++) {
                assertBurstFillsExactlyOneSlot(timetableId, executor);
                assertThat(jdbc.update("delete from timetable_entries where timetable_id = ? and course_key like ?",
                        timetableId, "burst-%")).isEqualTo(1);
            }
        } finally {
            executor.shutdownNow();
        }
    }

    private void assertBurstFillsExactlyOneSlot(Long timetableId, ExecutorService executor) throws Exception {
        CountDownLatch ready = new CountDownLatch(REQUESTS_PER_ROUND);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Optional<ErrorCode>>> results = new ArrayList<>();
        try {
            for (int index = 0; index < REQUESTS_PER_ROUND; index++) {
                String courseKey = "burst-" + index;
                results.add(executor.submit(() -> {
                    ready.countDown();
                    assertThat(start.await(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
                    return tryAddCourse(timetableId, courseKey);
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
        assertThat(outcomes).filteredOn(Optional::isPresent)
                .hasSize(REQUESTS_PER_ROUND - 1)
                .allSatisfy(error -> assertThat(error).contains(ErrorCode.TIMETABLE_COURSE_LIMIT_EXCEEDED));
        assertThat(courseKeys(timetableId)).hasSize(COURSE_LIMIT);
    }

    private List<String> courseKeys(Long timetableId) {
        return jdbc.queryForList(SELECT_COURSE_KEYS, String.class, timetableId);
    }

    private Long createTimetableWithCourses(int courseCount) {
        Long timetableId = timetableService.createTimetable(new TimetableRequest("동시 추가", false)).getId();
        IntStream.range(0, courseCount).forEach(index -> jdbc.update(
                "insert into timetable_entries (timetable_id, course_key) values (?, ?)",
                timetableId, "existing-" + index));
        return timetableId;
    }

    private AddResults addCoursesConcurrently(Long timetableId, String secondCourse, boolean firstExists)
            throws Exception {
        CountDownLatch firstCheckedLimit = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        pauseFirstAddAfterLimitCheck(firstCheckedLimit, releaseFirst, firstExists);
        if (!FIRST_COURSE.equals(secondCourse)) {
            given(courseCatalog.existsByCourseKey(secondCourse)).willReturn(true);
        }

        ExecutorService executor = securityAwareExecutor(2);
        try {
            var firstAdd = executor.submit(() -> tryAddCourse(timetableId, FIRST_COURSE));
            assertThat(firstCheckedLimit.await(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
            var secondAdd = executor.submit(() -> tryAddCourse(timetableId, secondCourse));

            awaitTimetableLockWait(timetableId, secondAdd);
            releaseFirst.countDown();
            return new AddResults(firstAdd.get(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    secondAdd.get(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS));
        } finally {
            releaseFirst.countDown();
            executor.shutdownNow();
        }
    }

    private ExecutorService securityAwareExecutor(int concurrency) {
        return new DelegatingSecurityContextExecutorService(Executors.newFixedThreadPool(concurrency));
    }

    private Optional<ErrorCode> tryAddCourse(Long timetableId, String courseKey) {
        try {
            timetableService.addCourse(timetableId, courseKey);
            return Optional.empty();
        } catch (CustomException exception) {
            return Optional.of(exception.getErrorCode());
        }
    }

    private void awaitTimetableLockWait(Long timetableId, Future<?> secondAdd)
            throws SQLException, InterruptedException {
        try (var connection = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", MYSQL.getPassword());
                var statement = connection.prepareStatement(SELECT_TIMETABLE_LOCK_WAIT)) {
            statement.setString(1, timetableId.toString());
            statement.setQueryTimeout(2);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(REQUEST_TIMEOUT_SECONDS);
            while (System.nanoTime() - deadline < 0) {
                assertThat(secondAdd.isDone()).as("두 번째 요청이 락 대기 없이 완료되면 안 된다").isFalse();
                try (var result = statement.executeQuery()) {
                    if (result.next() && result.getBoolean(1)) {
                        return;
                    }
                }
                TimeUnit.MILLISECONDS.sleep(25);
            }
            throw new AssertionError("두 번째 강좌 추가 요청의 시간표 행 잠금 대기를 확인하지 못했다");
        }
    }

    private void pauseFirstAddAfterLimitCheck(
            CountDownLatch firstCheckedLimit, CountDownLatch releaseFirst, boolean courseExists) {
        given(courseCatalog.existsByCourseKey(FIRST_COURSE)).willAnswer(invocation -> {
            firstCheckedLimit.countDown();
            assertThat(releaseFirst.await(25, TimeUnit.SECONDS)).isTrue();
            return courseExists;
        });
    }

    private record AddResults(Optional<ErrorCode> first, Optional<ErrorCode> second) {
    }
}
