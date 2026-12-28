package bhoon.sugang_helper.academic.crawling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import bhoon.sugang_helper.academic.course.dto.external.ParsedCourse;
import bhoon.sugang_helper.academic.crawling.client.CourseApiClient;
import bhoon.sugang_helper.academic.crawling.client.CourseApiClient.Query;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class CourseCrawlFetcherTest {

    private static final String YEAR = "2026";
    private static final String SEMESTER = "U211600025";
    private static final String REGULAR_SEMESTER = "U211600020";
    private static final String SUBJECT_CODE_PREFIX = "COMP";
    private static final String SUBJECT_CODE = "COMP101";
    private static final String SECOND_SUBJECT_CODE = "COMP102";
    private static final String PARTITION_CONFIG_FIELD = "partitionMajorByYear";
    private static final List<String> CERT_DIVISIONS = List.of("1", "2", "5", "7", "3", "4");
    private static final long WAIT_TIMEOUT_SECONDS = 10;
    private static final long WORKER_RELEASE_TIMEOUT_SECONDS = 20;
    private static final String EMPTY_RESPONSE = "{\"dsEstSbjList\":[]}";

    @Mock
    private CourseApiClient apiClient;

    @Mock
    private CourseApiClient.Session session;

    private CourseCrawlFetcher fetcher;

    @BeforeEach
    void setUp() {
        given(apiClient.openSession()).willReturn(session);
        fetcher = new CourseCrawlFetcher(apiClient, new JbnuCourseParser());
        ReflectionTestUtils.setField(fetcher, "certDivisions", CERT_DIVISIONS);
        ReflectionTestUtils.setField(fetcher, PARTITION_CONFIG_FIELD, false);
    }

    @Test
    @DisplayName("실제 파서로 전체 응답을 파싱한 뒤 불변 목록으로 반환한다")
    void fetch_ReturnsCompleteParsedList() {

        stubResponses(Map.of("1", courseResponse(SUBJECT_CODE), "2", courseResponse(SECOND_SUBJECT_CODE)));


        List<ParsedCourse> courses = fetcher.fetch(YEAR, SEMESTER);


        assertThat(courses).extracting(ParsedCourse::courseKey).containsExactly(
                "2026:U211600025:COMP101:01", "2026:U211600025:COMP102:01");
        assertThatThrownBy(() -> courses.add(courses.get(0))).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("서로 다른 분류의 courseKey가 중복이면 빈 분류가 있어도 거부한다")
    void fetch_RejectsDuplicateCourseKeys() {

        stubResponses(Map.of("2", courseResponse(SUBJECT_CODE), "3", courseResponse(SUBJECT_CODE)));


        assertThatThrownBy(() -> fetcher.fetch(YEAR, SEMESTER))
                .isInstanceOf(CustomException.class)
                .satisfies(exception -> assertThat(((CustomException) exception).getErrorCode())
                        .isEqualTo(ErrorCode.CRAWLER_PARSING_ERROR));
    }

    @Test
    @DisplayName("빈 분류가 있어도 설정된 모든 분류를 각각 한 번 조회한다")
    void fetch_RequestsEveryConfiguredDivisionOnce() {

        stubResponses(Map.of("1", courseResponse(SUBJECT_CODE)));


        fetcher.fetch(YEAR, SEMESTER);


        assertAllDivisionsRequested();
    }

    @Test
    @Timeout(35)
    @DisplayName("계절학기 분류를 응답 대기 없이 시작하고 결과를 설정 순서로 반환한다")
    void fetch_StartsAllSeasonalDivisionsAndPreservesResultOrder() throws Exception {

        var allStarted = new CountDownLatch(CERT_DIVISIONS.size());
        var releaseRequests = new CountDownLatch(1);
        given(session.fetchCourseDataStream(eq(YEAR), eq(SEMESTER), any(Query.class), any(Runnable.class)))
                .willAnswer(invocation -> {
                    String division = beginRequest(invocation).certDivision();
                    allStarted.countDown();
                    awaitWorkerRelease(releaseRequests, "요청 완료 허용");
                    return responseStream(courseResponse(SUBJECT_CODE_PREFIX + division));
                });


        try (var executor = Executors.newSingleThreadExecutor()) {
            var result = executor.submit(() -> fetcher.fetch(YEAR, SEMESTER));
            try {
                await(allStarted, "모든 요청 시작");
                assertThat(result.isDone()).isFalse();
            } finally {
                releaseRequests.countDown();
            }
            assertThat(result.get(WAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS)).extracting(ParsedCourse::subjectCode)
                    .containsExactly("COMP1", "COMP2", "COMP5", "COMP7", "COMP3", "COMP4");
        }
        assertAllDivisionsRequested();
    }

    @Test
    @Timeout(35)
    @DisplayName("학부전공을 학년별로 나눠 상한 없이 가상 스레드에서 실행하고 설정 순서를 복원한다")
    void fetch_PartitionsMajorAndOverlapsAllVirtualThreadRequests() throws Exception {

        ReflectionTestUtils.setField(fetcher, PARTITION_CONFIG_FIELD, true);
        List<Query> dispatchOrder = List.of(wholeDivision("5"), majorYear("002"), majorYear("003"),
                majorYear("004"), wholeDivision("2"), majorYear("001"), majorYear("005"), majorYear("006"),
                majorYear("000"), wholeDivision("7"), wholeDivision("3"), wholeDivision("4"));
        List<Query> started = new CopyOnWriteArrayList<>();
        CountDownLatch allStarted = new CountDownLatch(dispatchOrder.size());
        CountDownLatch releaseRequests = new CountDownLatch(1);
        given(session.fetchCourseDataStream(eq(YEAR), eq(REGULAR_SEMESTER), any(Query.class), any(Runnable.class)))
                .willAnswer(invocation -> {
                    Query query = invocation.getArgument(2);
                    assertThat(Thread.currentThread().isVirtual()).isTrue();
                    started.add(query);
                    beginRequest(invocation);
                    allStarted.countDown();
                    awaitWorkerRelease(releaseRequests, "요청 완료 허용");
                    return responseStream(courseResponse(SUBJECT_CODE_PREFIX + query.certDivision()
                            + query.gradeCode()));
                });


        try (var executor = Executors.newSingleThreadExecutor()) {
            var result = executor.submit(() -> fetcher.fetch(YEAR, REGULAR_SEMESTER));
            try {
                await(allStarted, "모든 요청 시작");
                assertThat(result.isDone()).isFalse();
            } finally {
                releaseRequests.countDown();
            }
            assertThat(result.get(WAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS)).extracting(ParsedCourse::subjectCode)
                    .containsExactly("COMP1SUSR017.001", "COMP1SUSR017.002", "COMP1SUSR017.003", "COMP1SUSR017.004",
                            "COMP1SUSR017.005", "COMP1SUSR017.006", "COMP1SUSR017.000", "COMP2", "COMP5", "COMP7",
                            "COMP3", "COMP4");
        }
        assertThat(started).containsExactlyElementsOf(dispatchOrder);
        verify(session).close();
    }

    @Test
    @DisplayName("여러 학년 조회에 같은 강의가 나오면 동일한 행을 한 번만 반환한다")
    void fetch_MergesIdenticalRowsAcrossGrades() {

        ReflectionTestUtils.setField(fetcher, PARTITION_CONFIG_FIELD, true);
        String sharedCourse = courseResponse(SUBJECT_CODE);
        stubPartitionResponses(Map.of(majorYear("001"), sharedCourse, majorYear("002"), sharedCourse));


        List<ParsedCourse> courses = fetcher.fetch(YEAR, REGULAR_SEMESTER);


        assertThat(courses).extracting(ParsedCourse::subjectCode).containsExactly(SUBJECT_CODE);
        verify(session, never()).fetchCourseDataStream(eq(YEAR), eq(REGULAR_SEMESTER), eq(wholeDivision("1")),
                any(Runnable.class));
    }

    @Test
    @DisplayName("학년별 응답의 수강 인원이 다르면 학부전공 전체 조회 결과를 사용한다")
    void fetch_RefetchesMajorWhenOverlappingRowsDisagree() {

        ReflectionTestUtils.setField(fetcher, PARTITION_CONFIG_FIELD, true);
        stubConflictingGrades(courseResponse(SUBJECT_CODE, 19));


        List<ParsedCourse> courses = fetcher.fetch(YEAR, REGULAR_SEMESTER);


        assertThat(courses).extracting(ParsedCourse::subjectCode)
                .containsExactly(SUBJECT_CODE, SECOND_SUBJECT_CODE);
        assertThat(courses.getFirst().current()).isEqualTo(19);
        verify(session).fetchCourseDataStream(eq(YEAR), eq(REGULAR_SEMESTER), eq(wholeDivision("1")),
                any(Runnable.class));
    }

    @Test
    @DisplayName("수강 인원이 충돌한 뒤 학부전공 전체 조회가 비어 있으면 수집을 거부한다")
    void fetch_RejectsEmptyWholeMajorFallback() {

        ReflectionTestUtils.setField(fetcher, PARTITION_CONFIG_FIELD, true);
        stubConflictingGrades(EMPTY_RESPONSE);


        assertThatThrownBy(() -> fetcher.fetch(YEAR, REGULAR_SEMESTER))
                .isInstanceOfSatisfying(CustomException.class,
                        failure -> assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.CRAWLER_PARSING_ERROR));
        verify(session).fetchCourseDataStream(eq(YEAR), eq(REGULAR_SEMESTER), eq(wholeDivision("1")),
                any(Runnable.class));
    }

    @Test
    @DisplayName("학년 간 수강 인원이 충돌해도 다른 학년 응답 내부의 중복은 거부한다")
    void fetch_RejectsDuplicateRowsWithinALaterGrade() {

        ReflectionTestUtils.setField(fetcher, PARTITION_CONFIG_FIELD, true);
        String duplicatedGrade = """
                {"dsEstSbjList":[
                  {"SBJCT_CD":"COMP102","DVCLS_NO":"01","SBJCT_NM":"컴퓨터프로그래밍"},
                  {"SBJCT_CD":"COMP102","DVCLS_NO":"01","SBJCT_NM":"컴퓨터프로그래밍"}
                ]}
                """;
        stubPartitionResponses(Map.of(majorYear("001"), courseResponse(SUBJECT_CODE, 13),
                majorYear("002"), courseResponse(SUBJECT_CODE, 17), majorYear("003"), duplicatedGrade));


        assertThatThrownBy(() -> fetcher.fetch(YEAR, REGULAR_SEMESTER))
                .isInstanceOfSatisfying(CustomException.class,
                        failure -> assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.CRAWLER_PARSING_ERROR));
        verify(session, never()).fetchCourseDataStream(eq(YEAR), eq(REGULAR_SEMESTER), eq(wholeDivision("1")),
                any(Runnable.class));
    }

    @Test
    @DisplayName("계절학기는 학년 분할을 켜도 유형별로만 조회한다")
    void fetch_UsesWholeDivisionsForSeasonalSemester() {

        ReflectionTestUtils.setField(fetcher, PARTITION_CONFIG_FIELD, true);
        stubResponses(Map.of("1", courseResponse(SUBJECT_CODE)));


        List<ParsedCourse> courses = fetcher.fetch(YEAR, SEMESTER);


        assertThat(courses).extracting(ParsedCourse::subjectCode).containsExactly(SUBJECT_CODE);
        assertAllDivisionsRequested();
    }

    @ParameterizedTest(name = "certDiv={0}이 비어 있어도 나머지 강의를 모두 반환한다")
    @ValueSource(strings = {"1", "2", "5", "7", "3", "4"})
    @DisplayName("첫 번째·중간·마지막 분류의 정상 빈 응답을 허용한다")
    void fetch_AllowsEmptyDivisionAtAnyPosition(String emptyDivision) {

        given(session.fetchCourseDataStream(eq(YEAR), eq(SEMESTER), any(Query.class), any(Runnable.class)))
                .willAnswer(invocation -> {
                    String division = beginRequest(invocation).certDivision();
                    return responseStream(division.equals(emptyDivision)
                            ? EMPTY_RESPONSE : courseResponse(SUBJECT_CODE_PREFIX + division));
                });


        List<ParsedCourse> courses = fetcher.fetch(YEAR, SEMESTER);


        assertThat(courses).extracting(ParsedCourse::subjectCode)
                .containsExactlyElementsOf(CERT_DIVISIONS.stream()
                        .filter(division -> !division.equals(emptyDivision))
                        .map(division -> SUBJECT_CODE_PREFIX + division)
                        .toList());
        assertAllDivisionsRequested();
    }

    @Test
    @DisplayName("모든 분류가 정상 빈 배열이면 전체 조회 후 C003으로 실패한다")
    void fetch_RejectsEmptyCombinedResult() {

        stubResponses(Map.of());


        assertThatThrownBy(() -> fetcher.fetch(YEAR, SEMESTER))
                .isInstanceOf(CustomException.class)
                .satisfies(exception -> assertThat(((CustomException) exception).getErrorCode())
                        .isEqualTo(ErrorCode.CRAWLER_NO_DATA));
        assertAllDivisionsRequested();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidDivisionResponses")
    @DisplayName("빈 분류와 정상 강의 뒤에서 실제 오류 응답이 오면 전체 조회가 실패한다")
    void fetch_RejectsInvalidResponseAfterEmptyDivision(String description, String response, ErrorCode errorCode) {

        stubResponses(Map.of("2", courseResponse(SUBJECT_CODE), "5", response));


        assertThatThrownBy(() -> fetcher.fetch(YEAR, SEMESTER))
                .as(description)
                .isInstanceOf(CustomException.class)
                .satisfies(exception -> assertThat(((CustomException) exception).getErrorCode()).isEqualTo(errorCode));
        verify(session).fetchCourseDataStream(eq(YEAR), eq(SEMESTER), eq(wholeDivision("5")), any(Runnable.class));
        verify(session).close();
    }

    @Test
    @DisplayName("빈 분류가 있어도 필수 강의 정보가 누락되면 전체 결과를 거부한다")
    void fetch_RejectsMissingRequiredFieldAfterEmptyDivision() {

        stubResponses(Map.of("2", "{\"dsEstSbjList\":[{\"SBJCT_CD\":\"COMP101\",\"DVCLS_NO\":\"01\"}]}"));


        assertThatThrownBy(() -> fetcher.fetch(YEAR, SEMESTER))
                .isInstanceOf(CustomException.class)
                .satisfies(exception -> assertThat(((CustomException) exception).getErrorCode())
                        .isEqualTo(ErrorCode.CRAWLER_PARSING_ERROR));
        assertAllDivisionsRequested();
    }

    @Test
    @Timeout(35)
    @DisplayName("전송 시작 전 통신 실패 시 후속 요청 없이 진행 중인 분류가 끝난 뒤 세션을 닫는다")
    void fetch_WaitsForInFlightDivisionBeforePropagatingFailure() throws Exception {

        CustomException failure = new CustomException(ErrorCode.CRAWLER_CONNECTION_ERROR);
        List<String> events = new CopyOnWriteArrayList<>();
        CountDownLatch siblingStarted = new CountDownLatch(1);
        CountDownLatch failureStarted = new CountDownLatch(1);
        CountDownLatch releaseSibling = new CountDownLatch(1);
        CountDownLatch sessionClosed = new CountDownLatch(1);
        doAnswer(invocation -> {
            events.add("session_closed");
            sessionClosed.countDown();
            return null;
        }).when(session).close();
        given(session.fetchCourseDataStream(eq(YEAR), eq(SEMESTER), any(Query.class), any(Runnable.class)))
                .willAnswer(invocation -> {
                    Query query = invocation.getArgument(2);
                    if (query.certDivision().equals("2")) {
                        await(siblingStarted, "진행 중인 분류 시작");
                        events.add("request_failed");
                        failureStarted.countDown();
                        throw failure;
                    }
                    events.add("sibling_started");
                    beginRequest(invocation);
                    siblingStarted.countDown();
                    awaitWorkerRelease(releaseSibling, "진행 중인 분류 완료 허용");
                    events.add("sibling_response_returned");
                    return responseStream(courseResponse(SUBJECT_CODE), () -> events.add("stream_closed"));
                });


        try (var executor = Executors.newSingleThreadExecutor()) {
            var result = executor.submit(() -> {
                try {
                    return fetcher.fetch(YEAR, SEMESTER);
                } catch (CustomException exception) {
                    events.add("failure_propagated");
                    throw exception;
                }
            });
            try {
                await(failureStarted, "통신 실패 발생");
                assertThat(sessionClosed.await(200, TimeUnit.MILLISECONDS)).isFalse();
                assertThat(result.isDone()).isFalse();
            } finally {
                releaseSibling.countDown();
            }
            assertThatThrownBy(() -> result.get(WAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .cause().isSameAs(failure);
        }
        assertThat(events).containsExactly("sibling_started", "request_failed", "sibling_response_returned",
                "stream_closed", "session_closed", "failure_propagated");
        verify(session).fetchCourseDataStream(eq(YEAR), eq(SEMESTER), eq(wholeDivision("1")), any(Runnable.class));
        verify(session).fetchCourseDataStream(eq(YEAR), eq(SEMESTER), eq(wholeDivision("2")), any(Runnable.class));
        verify(session, never()).fetchCourseDataStream(eq(YEAR), eq(SEMESTER), eq(wholeDivision("5")),
                any(Runnable.class));
        verify(session).close();
        verifyNoMoreInteractions(session);
    }

    private void await(CountDownLatch latch, String description) throws InterruptedException {
        assertThat(latch.await(WAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS)).as(description).isTrue();
    }

    private void awaitWorkerRelease(CountDownLatch latch, String description) throws InterruptedException {
        assertThat(latch.await(WORKER_RELEASE_TIMEOUT_SECONDS, TimeUnit.SECONDS)).as(description).isTrue();
    }

    private static Stream<Arguments> invalidDivisionResponses() {
        return Stream.of(
                Arguments.of("오류 envelope와 빈 배열", "{\"ERRMSGINFO\":{},\"dsEstSbjList\":[]}",
                        ErrorCode.CRAWLER_CONNECTION_ERROR),
                Arguments.of("목록 필드 누락", "{}", ErrorCode.CRAWLER_PARSING_ERROR),
                Arguments.of("배열 대신 객체", "{\"dsEstSbjList\":{}}", ErrorCode.CRAWLER_PARSING_ERROR),
                Arguments.of("배열 대신 null", "{\"dsEstSbjList\":null}", ErrorCode.CRAWLER_PARSING_ERROR),
                Arguments.of("잘못된 JSON", "{\"dsEstSbjList\":[", ErrorCode.CRAWLER_PARSING_ERROR),
                Arguments.of("강의 식별자 누락", "{\"dsEstSbjList\":[{\"DVCLS_NO\":\"01\"}]}",
                        ErrorCode.CRAWLER_PARSING_ERROR));
    }

    private void stubResponses(Map<String, String> responses) {
        given(session.fetchCourseDataStream(eq(YEAR), eq(SEMESTER), any(Query.class), any(Runnable.class)))
                .willAnswer(invocation -> responseStream(responses.getOrDefault(beginRequest(invocation).certDivision(),
                        EMPTY_RESPONSE)));
    }

    private void stubPartitionResponses(Map<Query, String> responses) {
        given(session.fetchCourseDataStream(eq(YEAR), eq(REGULAR_SEMESTER), any(Query.class), any(Runnable.class)))
                .willAnswer(invocation -> responseStream(responses.getOrDefault(beginRequest(invocation),
                        EMPTY_RESPONSE)));
    }

    private void stubConflictingGrades(String wholeMajorResponse) {
        stubPartitionResponses(Map.of(majorYear("001"), courseResponse(SUBJECT_CODE, 13),
                majorYear("002"), courseResponse(SUBJECT_CODE, 17),
                wholeDivision("1"), wholeMajorResponse,
                wholeDivision("2"), courseResponse(SECOND_SUBJECT_CODE)));
    }

    private void assertAllDivisionsRequested() {
        verify(apiClient).openSession();
        for (String division : CERT_DIVISIONS) {
            verify(session).fetchCourseDataStream(eq(YEAR), eq(SEMESTER), eq(wholeDivision(division)),
                    any(Runnable.class));
        }
        verify(session).close();
        verifyNoMoreInteractions(session);
    }

    private Query beginRequest(InvocationOnMock invocation) {
        Runnable onRequestStart = invocation.getArgument(3);
        onRequestStart.run();
        return invocation.getArgument(2);
    }

    private Query wholeDivision(String division) {
        return Query.whole(division);
    }

    private Query majorYear(String gradeSuffix) {
        return new Query("1", "SUSR017." + gradeSuffix);
    }

    private ByteArrayInputStream responseStream(String json) {
        return new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8));
    }

    private ByteArrayInputStream responseStream(String json, Runnable onClose) {
        return new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)) {
            @Override
            public void close() {
                onClose.run();
            }
        };
    }

    private String courseResponse(String subjectCode) {
        return courseResponse(subjectCode, 20);
    }

    private String courseResponse(String subjectCode, int current) {
        return """
                {"dsEstSbjList":[{
                  "SBJCT_CD":"%s",
                  "DVCLS_NO":"01",
                  "SBJCT_NM":"컴퓨터프로그래밍",
                  "PRM_NMPR_CNT":50,
                  "TLSN_RCNT":%d
                }]}
                """.formatted(subjectCode, current);
    }
}
