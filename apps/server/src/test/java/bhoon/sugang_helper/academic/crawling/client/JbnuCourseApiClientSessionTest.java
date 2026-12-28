package bhoon.sugang_helper.academic.crawling.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import bhoon.sugang_helper.academic.course.dto.external.ParsedCourse;
import bhoon.sugang_helper.academic.crawling.enums.CrawlerFailureStage;
import bhoon.sugang_helper.academic.crawling.exception.CrawlerUpstreamException;
import bhoon.sugang_helper.academic.crawling.service.CourseCrawlFetcher;
import bhoon.sugang_helper.academic.crawling.service.JbnuCourseParser;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.test.util.ReflectionTestUtils;

class JbnuCourseApiClientSessionTest {

    private static final String YEAR = "2026";
    private static final String SEMESTER = "U211600020";
    private static final String SESSION_COOKIE_PREFIX = "JSESSIONID=jump-";
    private static final String FIRST_SESSION_COOKIE = SESSION_COOKIE_PREFIX + "1";
    private static final String SECOND_SESSION_COOKIE = SESSION_COOKIE_PREFIX + "2";
    private static final String XB_DATA_PREFIX = "xb_data=";
    private static final long REQUEST_INTERVAL_MS = 100;

    private static final long HTTP_ARRIVAL_TOLERANCE_MS = 50;

    private final AtomicInteger bootstrapRequests = new AtomicInteger();
    private final AtomicInteger courseRequestCount = new AtomicInteger();
    private final CountDownLatch nextDivisionArrived = new CountDownLatch(1);
    private final List<CourseRequest> courseRequests = new CopyOnWriteArrayList<>();

    private HttpServer server;
    private ExecutorService serverExecutor;
    private JbnuCourseApiClient client;
    private CourseCrawlFetcher fetcher;
    private volatile boolean failSecondRequest;
    private volatile boolean holdFirstRequest;
    private volatile boolean failBootstrap;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serverExecutor = Executors.newCachedThreadPool();
        server.setExecutor(serverExecutor);
        server.createContext("/bootstrap", exchange -> {
            try (exchange) {
                int attempt = bootstrapRequests.incrementAndGet();
                if (failBootstrap) {
                    exchange.sendResponseHeaders(503, -1);
                    return;
                }
                exchange.getResponseHeaders().add("Set-Cookie", SESSION_COOKIE_PREFIX + attempt + "; Path=/");
                exchange.sendResponseHeaders(200, -1);
            }
        });
        server.createContext("/course", this::handleCourse);
        server.start();

        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        client = new JbnuCourseApiClient();
        ReflectionTestUtils.setField(client, "bootstrapUrl", baseUrl + "/bootstrap");
        ReflectionTestUtils.setField(client, "apiUrl", baseUrl + "/course");
        ReflectionTestUtils.setField(client, "timeoutMs", 8_000);
        ReflectionTestUtils.setField(client, "maxRetries", 1);
        ReflectionTestUtils.setField(client, "retryWaitMs", 0);
        ReflectionTestUtils.setField(client, "interRequestDelayMs", REQUEST_INTERVAL_MS);
        ReflectionTestUtils.setField(client, "maximumResponseBytes", 10 * 1024 * 1024);
        fetcher = new CourseCrawlFetcher(client, new JbnuCourseParser());
        ReflectionTestUtils.setField(fetcher, "certDivisions", List.of("1", "2"));
        ReflectionTestUtils.setField(fetcher, "partitionMajorByYear", false);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
        serverExecutor.close();
    }

    @Test
    @DisplayName("응답 크기 제한을 끄면 세션에서 받은 강의 본문을 끝까지 읽는다")
    void readsCoursesWithoutResponseLimit() {
        ReflectionTestUtils.setField(client, "maximumResponseBytes", 0);

        var courses = fetcher.fetch(YEAR, SEMESTER);

        assertThat(courses).hasSize(2);
    }

    @Test
    @DisplayName("수집마다 세션을 한 번 열고 해당 수집의 분류별 요청에 같은 쿠키를 보낸다")
    void reusesSessionWithinEachCrawl() {

        var first = fetcher.fetch(YEAR, SEMESTER);
        var second = fetcher.fetch(YEAR, SEMESTER);


        assertThat(first).hasSize(2);
        assertThat(second).hasSize(2);
        assertThat(bootstrapRequests).hasValue(2);
        assertThat(courseRequests).extracting(CourseRequest::cookie)
                .containsExactly(FIRST_SESSION_COOKIE, FIRST_SESSION_COOKIE,
                SECOND_SESSION_COOKIE, SECOND_SESSION_COOKIE);
        assertRequestSpacing(courseRequests.get(0), courseRequests.get(1));
        assertRequestSpacing(courseRequests.get(2), courseRequests.get(3));
    }

    @Test
    @DisplayName("첫 분류가 응답하기 전 후속 분류를 조회하고 실패한 조회만 새 세션으로 재시도한다")
    void retriesOnlyFailedDivisionWhileSiblingRequestIsStillRunning() {

        failSecondRequest = true;
        holdFirstRequest = true;
        ReflectionTestUtils.setField(fetcher, "certDivisions", List.of("1", "2", "5"));


        var courses = fetcher.fetch(YEAR, SEMESTER);


        assertThat(bootstrapRequests).hasValue(2);
        assertThat(courseRequests).hasSize(4);
        assertThat(courseRequests.subList(0, 2)).extracting(CourseRequest::cookie)
                .containsExactly(FIRST_SESSION_COOKIE, FIRST_SESSION_COOKIE);
        String failedBody = courseRequests.get(1).body();
        assertThat(courseRequests.get(0).body()).isNotEqualTo(failedBody);
        int retryIndex = courseRequests.get(2).body().equals(failedBody) ? 2 : 3;
        int otherIndex = 5 - retryIndex;
        assertThat(courseRequests.get(retryIndex).body()).isEqualTo(failedBody);
        assertThat(courseRequests.get(retryIndex).cookie()).isEqualTo(SECOND_SESSION_COOKIE);
        assertThat(courseRequests.get(otherIndex).body()).isNotIn(courseRequests.get(0).body(), failedBody);
        assertThat(courses).extracting(ParsedCourse::subjectCode)
                .containsExactly("COMP1", "COMP" + (retryIndex + 1), "COMP" + (otherIndex + 1));
        for (int index = 1; index < courseRequests.size(); index++) {
            assertRequestSpacing(courseRequests.get(index - 1), courseRequests.get(index));
        }
    }

    @Test
    @DisplayName("실패한 요청의 재시도가 성공하면 이후 새 요청은 갱신된 세션을 사용한다")
    void reusesRefreshedSessionAfterRetryCompletes() throws Exception {

        failSecondRequest = true;


        try (var session = client.openSession()) {
            for (String division : List.of("1", "2", "5")) {
                try (var response = session.fetchCourseDataStream(YEAR, SEMESTER, division)) {
                    assertThat(response.readAllBytes()).isNotEmpty();
                }
            }
        }


        assertThat(bootstrapRequests).hasValue(2);
        assertThat(courseRequests).extracting(CourseRequest::cookie)
                .containsExactly(FIRST_SESSION_COOKIE, FIRST_SESSION_COOKIE, SECOND_SESSION_COOKIE, SECOND_SESSION_COOKIE);
        assertThat(courseRequests.get(1).body()).isEqualTo(courseRequests.get(2).body());
    }

    @Test
    @Timeout(15)
    @DisplayName("학년별 조회에 공식 학년 코드를 포함하고 요청 시작 간격을 적용한다")
    void sendsGradeFiltersAndPacesPartitionedPosts() throws GeneralSecurityException {

        ReflectionTestUtils.setField(fetcher, "certDivisions", List.of("1", "2", "5", "7", "3", "4"));
        ReflectionTestUtils.setField(fetcher, "partitionMajorByYear", true);
        List<Filter> filters = List.of(new Filter("5", ""), grade("002"), grade("003"), grade("004"),
                new Filter("2", ""), grade("001"), grade("005"), grade("006"), grade("000"),
                new Filter("7", ""), new Filter("3", ""), new Filter("4", ""));


        var courses = fetcher.fetch(YEAR, SEMESTER);


        assertThat(courses).hasSize(filters.size());
        assertThat(courseRequests).hasSize(filters.size());
        assertThat(bootstrapRequests).hasValue(1);
        assertThat(courseRequests).extracting(CourseRequest::cookie).containsOnly(FIRST_SESSION_COOKIE);
        for (int index = 0; index < filters.size(); index++) {
            CourseRequest request = courseRequests.get(index);
            Filter filter = filters.get(index);
            assertThat(decodeBody(request.body()))
                    .contains("%40d1%23strCertDivCd=" + filter.division() + "&")
                    .contains("%40d1%23strScyrDivCd=" + filter.gradeCode() + "&");
            if (index > 0) {
                assertRequestSpacing(courseRequests.get(index - 1), request);
            }
        }
    }

    @Test
    @Timeout(5)
    @DisplayName("첫 조회가 세션 초기화에서 실패하면 예외를 전달하고 후속 조회를 시작하지 않는다")
    void propagatesBootstrapFailureBeforeStartingSecondDivision() {

        failBootstrap = true;


        assertThatThrownBy(() -> fetcher.fetch(YEAR, SEMESTER))
                .isInstanceOfSatisfying(CrawlerUpstreamException.class, failure -> {
                    assertThat(failure.stage()).isEqualTo(CrawlerFailureStage.JUMP_BOOTSTRAP);
                    assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.CRAWLER_CONNECTION_ERROR);
                });


        assertThat(bootstrapRequests).hasValue(2);
        assertThat(courseRequests).isEmpty();
    }

    private void handleCourse(HttpExchange exchange) throws IOException {
        try (exchange) {
            long arrivalNanos = System.nanoTime();
            int requestNumber = courseRequestCount.incrementAndGet();
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            courseRequests.add(new CourseRequest(exchange.getRequestHeaders().getFirst("Cookie"), body, arrivalNanos));
            if (failSecondRequest && requestNumber == 2) {
                exchange.sendResponseHeaders(503, -1);
                return;
            }
            if (holdFirstRequest && requestNumber == 1 && !awaitNextDivision()) {
                exchange.sendResponseHeaders(504, -1);
                return;
            }
            if (requestNumber == 4) {
                nextDivisionArrived.countDown();
            }
            byte[] response = """
                    {"dsEstSbjList":[{"SBJCT_CD":"COMP%s","DVCLS_NO":"01","SBJCT_NM":"자료구조"}]}
                    """.formatted(requestNumber).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
        }
    }

    private boolean awaitNextDivision() throws IOException {
        try {
            return nextDivisionArrived.await(4, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException(exception);
        }
    }

    private void assertRequestSpacing(CourseRequest first, CourseRequest second) {
        long arrivalGap = TimeUnit.NANOSECONDS.toMillis(second.arrivalNanos() - first.arrivalNanos());
        assertThat(arrivalGap).isGreaterThanOrEqualTo(REQUEST_INTERVAL_MS - HTTP_ARRIVAL_TOLERANCE_MS);
    }

    private String decodeBody(String body) throws GeneralSecurityException {
        assertThat(body).startsWith(XB_DATA_PREFIX);
        String payload = URLDecoder.decode(body.substring(XB_DATA_PREFIX.length()), StandardCharsets.UTF_8);
        String store = JbnuJumpRequestEncoder.derivedStore();
        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(store.getBytes(StandardCharsets.UTF_8), "AES"),
                new IvParameterSpec(new StringBuilder(store).reverse().substring(0, 16)
                        .getBytes(StandardCharsets.UTF_8)));
        return new String(cipher.doFinal(Base64.getDecoder().decode(payload)), StandardCharsets.UTF_8);
    }

    private Filter grade(String suffix) {
        return new Filter("1", "SUSR017." + suffix);
    }

    private record Filter(String division, String gradeCode) {
    }

    private record CourseRequest(String cookie, String body, long arrivalNanos) {
    }
}
