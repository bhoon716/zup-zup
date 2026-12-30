package bhoon.sugang_helper.e2e;

import static bhoon.sugang_helper.e2e.ModulithE2EFixture.COURSE_KEY;
import static bhoon.sugang_helper.e2e.ModulithE2EFixture.EMAIL;
import static bhoon.sugang_helper.e2e.ModulithE2EFixture.INBOX_OCCURRED_AT;
import static bhoon.sugang_helper.e2e.ModulithE2EFixture.PREFIX;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import bhoon.sugang_helper.SugangHelperApplication;
import bhoon.sugang_helper.academic.crawling.client.CourseApiClient;
import bhoon.sugang_helper.audit.repository.AdminActionLogRepository;
import bhoon.sugang_helper.common.alert.SlackAlertService;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.identity.auth.service.SessionInvalidator;
import bhoon.sugang_helper.identity.user.repository.UserRepository;
import bhoon.sugang_helper.seatalert.api.NotificationChannel;
import bhoon.sugang_helper.seatalert.notification.client.DiscordNotificationSender;
import bhoon.sugang_helper.seatalert.notification.client.EmailNotificationSender;
import bhoon.sugang_helper.seatalert.notification.client.WebPushNotificationSender;
import bhoon.sugang_helper.seatalert.notification.exception.NotificationProviderException;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationOutboxRepository;
import bhoon.sugang_helper.seatalert.notification.scheduler.SeatNotificationOutboxWorker;
import bhoon.sugang_helper.support.feedback.repository.FeedbackRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.session.data.redis.RedisIndexedSessionRepository;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@Tag("modulith-e2e")
@Testcontainers(disabledWithoutDocker = false)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(classes = {SugangHelperApplication.class, ModulithE2EFixture.class},
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.config.location=optional:classpath:/modulith-e2e-absent.yml")
@TestPropertySource("classpath:/modulith-e2e.properties")
@SuppressWarnings("PMD.AvoidDuplicateLiterals")
class ModulithEventIntegrationTest {

    private static final String MY_PROFILE = "/api/v1/users/me";
    private static final String INBOX = "/api/v1/notifications/inbox";
    private static final String SEAT_ALERT_EMAIL_PATH = "/notifications?seat_alert=email";
    private static final String ADMIN_ANNOUNCEMENTS = "/api/v1/admin/announcements";
    private static final String ADMIN_FEEDBACKS = "/api/v1/admin/feedbacks";
    private static final String REPLY_NOTIFICATION_TITLE = "문의에 답변이 등록되었습니다";

    @Container
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:6-alpine")).withExposedPorts(6379);

    @DynamicPropertySource
    static void isolatedRedis(DynamicPropertyRegistry properties) {
        properties.add("spring.data.redis.host", REDIS::getHost);
        properties.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @LocalServerPort private int port;

    @Autowired private ObjectMapper mapper;

    @Autowired private PlatformTransactionManager transactionManager;

    @Autowired private UserRepository userRepository;

    @Autowired private RedisIndexedSessionRepository sessionRepository;

    @Autowired private StringRedisTemplate redis;

    @MockitoSpyBean private SessionInvalidator sessionInvalidator;

    @MockitoBean private CourseApiClient courseApi;

    @MockitoBean private JavaMailSender mail;

    @MockitoBean private SlackAlertService slack;

    @MockitoBean private WebPushNotificationSender webPush;

    @MockitoBean private DiscordNotificationSender discord;

    @MockitoBean private EmailNotificationSender emailSender;

    @MockitoBean private SeatNotificationOutboxWorker worker;

    @MockitoSpyBean private SeatNotificationOutboxRepository outbox;

    @MockitoSpyBean private FeedbackRepository feedback;

    @MockitoSpyBean private AdminActionLogRepository audits;

    private ModulithE2EHttpClient http;
    private boolean simulatedProviderCall;

    @BeforeEach
    void resetThroughHttp() throws Exception {
        assertThat(transactionManager).isInstanceOf(JpaTransactionManager.class);
        simulatedProviderCall = false;
        http = new ModulithE2EHttpClient(port, mapper);
        http.refreshCsrf();
        assertThat(http.post("/reset").statusCode()).isEqualTo(200);
    }

    @AfterEach
    void externalTransportsWereNotCalled() {
        verifyNoInteractions(courseApi, mail);
        if (!simulatedProviderCall) {
            verifyNoInteractions(webPush, discord, emailSender);
        }
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("실제 HTTP 오류 로그는 마스킹과 검색 필드를 유지한 한 행 JSON으로 출력된다")
    void httpFailureProducesValidRedactedJsonLogs(CapturedOutput output) throws Exception {

        RuntimeException failure = new UnsupportedOperationException("token=private-runtime-token",
                new IllegalArgumentException("cookie=private-runtime-cookie"));
        failure.addSuppressed(new IOException("email=private-runtime@example.invalid"));
        doThrow(failure).when(outbox).save(any());

        HttpResponse<String> response = http.post("/crawl?token=private-query-token");
        List<JsonNode> records = jsonLogLines(output.getOut());

        assertThat(response.statusCode()).isEqualTo(500);
        assertThat(records).isNotEmpty().allSatisfy(record -> {
            assertThat(record.isObject()).isTrue();
            assertThat(record.path("@timestamp").asText()).isNotBlank();
            assertThat(record.path("level").asText()).isNotBlank();
            assertThat(record.path("message").asText()).isNotBlank();
            assertThat(record.path("environment").asText()).isEqualTo("E2E");
        });
        String correlationId = response.headers().firstValue("X-Error-Id").orElseThrow();
        JsonNode error = records.stream()
                .filter(record -> record.path("event").asText().equals("api_error"))
                .filter(record -> record.path("correlationId").asText().equals(correlationId))
                .findFirst().orElseThrow();
        assertThat(error.path("level").asText()).isEqualTo("ERROR");
        assertThat(error.path("errorCode").asText()).isEqualTo(ErrorCode.INTERNAL_ERROR.getCode());
        assertThat(error.path("exceptionType").asText()).isEqualTo("UnsupportedOperationException");
        assertThat(error.path("rootCauseType").asText()).isEqualTo("IllegalArgumentException");
        assertThat(error.path("status").asInt()).isEqualTo(500);
        assertThat(error.path("method").asText()).isEqualTo("POST");
        assertThat(error.path("path").asText()).isEqualTo(PREFIX + "/crawl");
        assertThat(error.path("stackTraceIncluded").asBoolean()).isTrue();
        assertThat(error.path("stack_trace").asText()).contains("Caused by:", "Suppressed:", "원문 메시지 생략");
        assertThat(output.getOut()).doesNotContain("private-runtime-token", "private-runtime-cookie",
                "private-runtime@example.invalid", "private-query-token");
    }

    private List<JsonNode> jsonLogLines(String output) throws IOException {
        List<JsonNode> records = new ArrayList<>();
        for (String line : output.lines().filter(value -> !value.isBlank()).toList()) {
            records.add(mapper.readTree(line));
        }
        return records;
    }

    @Test
    @DisplayName("전체 앱이 좌석 리스너를 발견하고 같은 결과의 Outbox를 한 번만 저장한다")
    void fullApplicationDiscoversOutboxListenerAndCommitsOnce() throws Exception {

        assertThat(http.post("/crawl").statusCode()).isEqualTo(200);

        JsonNode state = state();
        assertThat(state.path("current").asInt()).isEqualTo(59);
        assertThat(state.path("history").asInt()).isEqualTo(1);
        assertThat(state.path("outbox").asInt()).isEqualTo(1);
        assertThat(state.path("success").asInt()).isEqualTo(1);
        assertThat(state.path("termSuccess").asInt()).isEqualTo(1);
        assertThat(http.post("/crawl").statusCode()).isEqualTo(200);
        assertThat(state().path("outbox").asInt()).isEqualTo(1);

        HttpResponse<String> dispatch = http.post("/dispatch");
        assertThat(dispatch.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(dispatch.body()).path("claimed").asInt()).isZero();
        loginFixture();
        assertThat(firstSeatAlert("").path("courseKey").asText()).isEqualTo(COURSE_KEY);
        assertThat(seatAlerts("").required("page").required("totalElements").asInt()).isEqualTo(1);
    }

    @Nested
    class Withdrawal {

        @Test
        @DisplayName("호출자 롤백 시 탈퇴 리스너의 DB 변경과 두 기기의 인증 상태를 보존한다")
        void callerFailureRollsBackAllWithdrawalListeners() throws Exception {
            seedInbox(1);
            WithdrawalSessions sessions = loginTwoDevicesWithVerifiedEmail();

            assertThat(http.post("/withdraw").statusCode()).isEqualTo(500);

            assertWithdrawalRolledBack(state(), 2);
            assertSessionsPreserved(sessions);
            assertThat(seatAlerts("").required("page").required("totalElements").asInt()).isEqualTo(1);
            assertThat(sessions.otherDevice().get(MY_PROFILE).statusCode()).isEqualTo(200);
        }

        @Test
        @DisplayName("실제 탈퇴 API의 리스너 실패는 DB와 기존 세션을 유지한다")
        void withdrawalListenerFailureReachesHttpAndRollsBackAccount() throws Exception {
            WithdrawalSessions sessions = loginTwoDevicesWithVerifiedEmail();
            doThrow(new IllegalStateException("forced isolated feedback failure"))
                    .when(feedback).findAllByUserId(any());

            assertThat(deleteMyProfile().statusCode()).isEqualTo(500);

            assertWithdrawalRolledBack(state(), 1);
            assertSessionsPreserved(sessions);
            assertThat(http.get(MY_PROFILE).statusCode()).isEqualTo(200);
            assertThat(sessions.otherDevice().get(MY_PROFILE).statusCode()).isEqualTo(200);
        }

        @Test
        @DisplayName("실제 탈퇴 API가 커밋되면 계정 관련 데이터와 두 기기의 인증 상태를 정리한다")
        void committedWithdrawalClearsBothDevicesAndVerification() throws Exception {
            seedInbox(1);
            WithdrawalSessions sessions = loginTwoDevicesWithVerifiedEmail();

            assertThat(deleteMyProfile().statusCode()).isEqualTo(200);

            JsonNode state = state();
            assertThat(state.path("withdrawn").asInt()).isEqualTo(1);
            assertThat(state.path("activeSubscriptions").asInt()).isEqualTo(1);
            assertThat(state.path("activeFeedback").asInt()).isZero();
            assertThat(state.path("activeInbox").asInt()).isEqualTo(1);
            assertThat(state.path("devices").asInt()).isZero();
            assertThat(redis.hasKey(sessions.verificationKey())).isFalse();
            assertThat(sessionRepository.findById(sessions.currentSessionId())).isNull();
            assertThat(sessionRepository.findById(sessions.otherSessionId())).isNull();
            assertThat(http.get(MY_PROFILE).statusCode()).isEqualTo(401);
            assertThat(sessions.otherDevice().get(MY_PROFILE).statusCode()).isEqualTo(401);
            assertThat(http.get(INBOX).statusCode()).isEqualTo(401);
            loginFixture("?other=true");
            assertThat(seatAlerts("").required("page").required("totalElements").asInt()).isEqualTo(1);
        }

        @Test
        @DisplayName("세션 일괄 정리에 실패해도 탈퇴는 유지되고 남은 세션은 인증에서 거절한다")
        void sessionCleanupFailureStillDeniesAccessFromAnotherDevice() throws Exception {
            WithdrawalSessions sessions = loginTwoDevicesWithVerifiedEmail();
            doThrow(new DataAccessResourceFailureException("isolated cleanup failure"))
                    .when(sessionInvalidator).invalidateAll(sessions.userId(), EMAIL);

            assertThat(deleteMyProfile().statusCode()).isEqualTo(200);

            assertThat(state().path("withdrawn").asInt()).isEqualTo(1);
            assertThat(redis.hasKey(sessions.verificationKey())).isFalse();
            assertThat(sessionRepository.findById(sessions.currentSessionId())).isNull();
            assertThat(sessionRepository.findById(sessions.otherSessionId())).isNotNull();
            assertThat(sessions.otherDevice().get(MY_PROFILE).statusCode()).isEqualTo(401);
            assertThat(sessionRepository.findById(sessions.otherSessionId())).isNull();
        }

        private WithdrawalSessions loginTwoDevicesWithVerifiedEmail() throws Exception {
            loginFixture();
            ModulithE2EHttpClient otherDevice = loginSecondDevice();
            Long userId = userRepository.findByEmail(EMAIL).orElseThrow().getId();
            String currentSessionId = http.sessionId();
            String otherSessionId = otherDevice.sessionId();
            String verifiedKey = seedVerifiedEmail(userId);
            assertThat(currentSessionId).isNotEqualTo(otherSessionId);
            assertThat(sessionRepository.findById(currentSessionId)).isNotNull();
            assertThat(sessionRepository.findById(otherSessionId)).isNotNull();
            return new WithdrawalSessions(userId, otherDevice, currentSessionId, otherSessionId, verifiedKey);
        }

        private void assertSessionsPreserved(WithdrawalSessions sessions) {
            assertThat(sessionRepository.findById(sessions.currentSessionId())).isNotNull();
            assertThat(sessionRepository.findById(sessions.otherSessionId())).isNotNull();
            assertThat(redis.opsForValue().get(sessions.verificationKey())).isEqualTo("true");
        }

        private ModulithE2EHttpClient loginSecondDevice() throws Exception {
            ModulithE2EHttpClient device = new ModulithE2EHttpClient(port, mapper);
            device.refreshCsrf();
            assertThat(device.post("/login").statusCode()).isEqualTo(200);
            assertThat(device.get(MY_PROFILE).statusCode()).isEqualTo(200);
            return device;
        }

        private String seedVerifiedEmail(Long userId) {
            String key = "EMAIL_VERIFIED:" + userId + ":" + EMAIL;
            redis.opsForValue().set(key, "true", Duration.ofMinutes(10));
            return key;
        }

        private HttpResponse<String> deleteMyProfile() throws Exception {
            return http.delete(MY_PROFILE);
        }

        private record WithdrawalSessions(Long userId, ModulithE2EHttpClient otherDevice, String currentSessionId,
                String otherSessionId, String verificationKey) {
        }

    }

    @Test
    @DisplayName("자동 등록된 리스너는 트랜잭션 밖의 이벤트 처리를 거부한다")
    void automaticallyRegisteredListenersRejectEventsOutsideATransaction() throws Exception {

        assertThat(http.post("/outside?event=seat").statusCode()).isEqualTo(500);
        assertThat(http.post("/outside?event=withdrawal").statusCode()).isEqualTo(500);
        assertCatalogRolledBack(state());
        assertWithdrawalRolledBack(state(), 1);
    }

    @Test
    @DisplayName("찜 검색은 모듈 계약을 거쳐 인증된 사용자의 목록만 조회한다")
    void wishedOnlySearchUsesTheAuthenticatedUserAcrossTheModuleContract() throws Exception {

        assertThat(http.post("/seed-search").statusCode()).isEqualTo(200);
        loginFixture();

        JsonNode result = search(Map.of("isWishedOnly", true, "userId", 999999L), 0);

        assertThat(result.path("content").size()).isEqualTo(1);
        assertThat(result.path("content").get(0).path("courseKey").asText()).isEqualTo("modulith-course-b");
    }

    @Nested
    class InboxQueries {
        @Test
        @DisplayName("발송 채널을 끈 상태에서 오래된 빈자리 알림을 정해진 순서와 크기로 조회하고 기호를 검색한다")
        void inboxPersistsSeatOpeningsAndPagesByOccurrenceAndId() throws Exception {

            seedInbox(32);
            seedInboxViews();
            assertThat(http.get(INBOX).statusCode()).isEqualTo(401);
            loginFixture();

            JsonNode first = seatAlerts("?size=1");
            JsonNode second = seatAlerts("?page=1");
            JsonNode literalMatch = seatAlerts("?keyword=%20sql%25_%21%20&read=UNREAD&type=SEAT_OPENED");
            JsonNode legacyMatch = seatAlerts("?courseName=sql%25_%21");
            JsonNode oldest = seatAlerts("?sort=OLDEST");

            assertThat(first.required("page").required("number").asInt()).isZero();
            assertThat(second.required("page").required("number").asInt()).isEqualTo(1);
            assertThat(first.required("page").required("totalElements").asInt()).isEqualTo(33);
            assertThat(first.required("page").required("totalPages").asInt()).isEqualTo(2);
            assertThat(first.path("content").get(0).path("type").asText()).isEqualTo("ANNOUNCEMENT");
            assertThat(first.path("content").size()).isEqualTo(30);
            assertThat(second.path("content").size()).isEqualTo(3);
            List<Long> ids = new ArrayList<>();
            first.path("content").forEach(item -> ids.add(item.path("id").asLong()));
            second.path("content").forEach(item -> ids.add(item.path("id").asLong()));
            assertThat(ids).doesNotHaveDuplicates().isSortedAccordingTo(Comparator.reverseOrder());
            assertThat(literalMatch.required("page").required("totalElements").asInt()).isEqualTo(1);
            JsonNode item = literalMatch.path("content").get(0);
            assertThat(legacyMatch.path("content")).isEqualTo(literalMatch.path("content"));
            assertThat(oldest.path("content").get(0).path("id").asLong()).isEqualTo(ids.getLast());
            assertThat(oldest.path("content").get(1).path("id").asLong()).isEqualTo(ids.get(ids.size() - 2));

            mutateInbox("PATCH", "/" + ids.getFirst() + "/read");
            JsonNode unreadFirst = seatAlerts("?sort=UNREAD_FIRST&page=1");
            assertThat(unreadFirst.path("content").get(1).path("id").asLong()).isEqualTo(ids.getLast());
            assertThat(unreadFirst.path("content").get(2).path("id").asLong()).isEqualTo(ids.getFirst());
            assertThat(item.path("courseName").asText()).isEqualTo("SQL%_! 분석");
            assertThat(item.path("courseKey").asText()).isEqualTo(COURSE_KEY);
            assertThat(item.path("availableSeats").asInt()).isEqualTo(1);
            assertThat(item.path("occurredAt").asText()).isEqualTo(INBOX_OCCURRED_AT);
            assertThat(item.path("readAt").isNull()).isTrue();
            assertThat(state().path("activeInbox").asInt()).isEqualTo(68);
            assertThat(http.get("/api/v1/notifications/history").statusCode()).isEqualTo(200);
            assertThat(http.get(INBOX + "?page=-1").statusCode()).isEqualTo(400);
            assertThat(http.get(INBOX + "?sort=id,asc").statusCode()).isEqualTo(400);
            assertThat(http.get(INBOX + "?view=unknown").statusCode()).isEqualTo(400);
        }

        @Test
        @DisplayName("알림 탭의 유형과 전체 읽음은 로그인한 사용자의 선택한 탭으로 제한된다")
        void inboxViewsAndReadMutationsAreScopedAndIdempotent() throws Exception {

            seedInbox(2);
            seedInboxViews();
            loginFixture("?other=true");
            long otherId = firstSeatAlert("?read=UNREAD").path("id").asLong();
            loginFixture();
            long readId = firstSeatAlert("?type=SEAT_OPENED").path("id").asLong();

            List<String> inboxTypes = new ArrayList<>();
            inbox("").path("content").forEach(item -> inboxTypes.add(item.path("type").asText()));
            assertThat(inboxTypes).containsExactlyInAnyOrder("FEEDBACK_REPLY", "DELIVERY_FAILED", "DEVICE_REREGISTRATION");
            assertThat(inbox("?type=SEAT_OPENED").required("page").required("totalElements").asInt()).isZero();
            assertThat(inbox("?type=ANNOUNCEMENT").required("page").required("totalElements").asInt()).isZero();
            assertThat(seatAlerts("?type=DELIVERY_FAILED").required("page").required("totalElements").asInt()).isZero();

            mutateInbox("PATCH", "/" + otherId + "/read");
            mutateInbox("PATCH", "/" + readId + "/read");
            String readAt = firstSeatAlert("?read=READ").path("readAt").asText();
            assertThat(readAt).isNotBlank();
            mutateInbox("PATCH", "/" + readId + "/read");
            assertThat(firstSeatAlert("?read=READ").path("readAt").asText()).isEqualTo(readAt);

            assertThat(http.apiMutation("DELETE", INBOX + "/" + readId).statusCode()).isEqualTo(404);
            assertThat(seatAlerts("").required("page").required("totalElements").asInt()).isEqualTo(3);

            mutateInbox("PATCH", "/read-all");
            assertThat(inbox("?read=UNREAD").required("page").required("totalElements").asInt()).isZero();
            assertThat(inbox("?read=READ").required("page").required("totalElements").asInt()).isEqualTo(3);
            assertThat(seatAlerts("?read=UNREAD").required("page").required("totalElements").asInt()).isEqualTo(2);

            mutateInbox("PATCH", "/read-all?view=SEAT_ALERTS");
            assertThat(seatAlerts("?read=UNREAD").required("page").required("totalElements").asInt()).isZero();
            assertThat(seatAlerts("?read=READ").required("page").required("totalElements").asInt()).isEqualTo(3);

            loginFixture("?other=true");
            assertThat(seatAlerts("?read=UNREAD").required("page").required("totalElements").asInt()).isEqualTo(2);
        }

        private void seedInboxViews() throws Exception {
            assertThat(http.post("/seed-inbox-views").statusCode()).isEqualTo(200);
        }
    }

    @Nested
    class InboxPublications {
        @Test
        @DisplayName("중요 공지만 알림함에 들어오고 공지 복원 뒤 같은 읽음 알림으로 확인한다")
        void importantAnnouncementPreservesItsInboxItemOnRestore() throws Exception {

            simulatedProviderCall = true;
            given(emailSender.supports(NotificationChannel.EMAIL)).willReturn(true);
            assertThat(http.post("/enable-email").statusCode()).isEqualTo(200);
            loginFixture("?admin=true");
            assertThat(http.apiPost(ADMIN_ANNOUNCEMENTS, Map.of("title", "일반 공지", "content", "내용")).statusCode())
                    .isEqualTo(200);
            HttpResponse<String> created = http.apiPost(ADMIN_ANNOUNCEMENTS,
                    Map.of("title", "중요 공지", "content", "중요 내용", "notify", true));
            assertThat(created.statusCode()).isEqualTo(200);
            assertThat(http.post("/dispatch-inbox").statusCode()).isEqualTo(200);
            verify(emailSender).sendDelivery(any(), eq("중요 공지"), anyString(), anyString(), eq("/notifications"));
            long announcementId = mapper.readTree(created.body()).path("id").asLong();
            loginFixture();
            JsonNode announcement = firstSeatAlert("?type=ANNOUNCEMENT");
            long inboxId = announcement.path("id").asLong();
            assertThat(announcement.path("title").asText()).isEqualTo("중요 공지");
            assertThat(announcement.path("targetId").asLong()).isEqualTo(announcementId);
            assertThat(firstSeatAlert(keywordQuery("중요 공지")).path("id").asLong()).isEqualTo(inboxId);
            assertThat(firstSeatAlert(keywordQuery("내용을 확인")).path("id").asLong()).isEqualTo(inboxId);
            assertThat(seatAlerts("?type=ANNOUNCEMENT").required("page").required("totalElements").asInt()).isEqualTo(1);
            mutateInbox("PATCH", "/" + inboxId + "/read");

            loginFixture("?admin=true");
            assertThat(http.apiMutation("DELETE", ADMIN_ANNOUNCEMENTS + "/" + announcementId).statusCode()).isEqualTo(200);
            loginFixture();
            assertThat(firstSeatAlert("?type=ANNOUNCEMENT").path("available").asBoolean()).isFalse();
            assertThat(seatAlerts(keywordQuery("중요 공지")).required("page").required("totalElements").asInt()).isZero();
            assertThat(seatAlerts(keywordQuery("내용을 확인")).required("page").required("totalElements").asInt()).isZero();
            assertThat(firstSeatAlert(keywordQuery("확인할 수 없는")).path("id").asLong()).isEqualTo(inboxId);
            assertThat(http.get("/api/v1/announcements/" + announcementId).statusCode()).isEqualTo(404);
            loginFixture("?admin=true");
            assertThat(http.apiMutation("PATCH", ADMIN_ANNOUNCEMENTS + "/" + announcementId + "/restore").statusCode())
                    .isEqualTo(200);

            loginFixture();
            JsonNode restored = firstSeatAlert("?type=ANNOUNCEMENT&read=READ");
            assertThat(restored.path("id").asLong()).isEqualTo(inboxId);
            assertThat(restored.path("available").asBoolean()).isTrue();
            assertThat(http.get("/api/v1/announcements/" + announcementId).statusCode()).isEqualTo(200);
            assertThat(seatAlerts("?type=ANNOUNCEMENT").required("page").required("totalElements").asInt()).isEqualTo(1);
        }

        @Test
        @DisplayName("문의 답변과 최종 발송 실패는 작성자에게만 보이고 답변 삭제는 도착 알림만 숨긴다")
        void replyInboxIsPrivateAndFollowsReplyDeletion() throws Exception {

            simulatedProviderCall = true;
            given(emailSender.supports(NotificationChannel.EMAIL)).willReturn(true);
            doThrow(new NotificationProviderException(ErrorCode.EMAIL_SEND_ERROR, false,
                    "isolated-permanent-failure", 400, null))
                    .when(emailSender).sendDelivery(any(), eq(REPLY_NOTIFICATION_TITLE), anyString(), anyString(),
                            eq("/notifications"));
            assertThat(http.post("/enable-email").statusCode()).isEqualTo(200);
            loginFixture();
            HttpResponse<String> feedbacks = http.get("/api/v1/feedbacks/me");
            assertThat(feedbacks.statusCode()).isEqualTo(200);
            long feedbackId = mapper.readTree(feedbacks.body()).path("content").get(0).path("id").asLong();

            loginFixture("?admin=true");
            HttpResponse<String> reply = http.apiPost(ADMIN_FEEDBACKS + "/" + feedbackId + "/reply",
                    Map.of("content", "작성자에게만 보이는 답변"));
            assertThat(reply.statusCode()).isEqualTo(201);
            assertThat(http.post("/dispatch-inbox").statusCode()).isEqualTo(200);
            verify(emailSender).sendDelivery(any(), eq(REPLY_NOTIFICATION_TITLE), anyString(), anyString(),
                    eq("/notifications"));
            assertThat(http.post("/dispatch-inbox").statusCode()).isEqualTo(200);
            verify(emailSender, times(1)).sendDelivery(any(), anyString(), anyString(), anyString(), eq("/notifications"));
            long replyId = mapper.readTree(reply.body()).asLong();
            assertThat(inbox("?type=FEEDBACK_REPLY").required("page").required("totalElements").asInt()).isZero();
            loginFixture();
            JsonNode notice = firstInboxItem("?type=FEEDBACK_REPLY&read=UNREAD");
            assertThat(notice.path("targetId").asLong()).isEqualTo(feedbackId);
            assertThat(notice.path("message").asText()).doesNotContain("작성자에게만 보이는 답변");
            assertThat(firstInboxItem("?type=DELIVERY_FAILED").path("title").asText())
                    .isEqualTo("이메일 알림 발송 실패");
            loginFixture("?admin=true");
            assertThat(http.apiMutation("DELETE", ADMIN_FEEDBACKS + "/reply/" + replyId).statusCode()).isEqualTo(204);

            loginFixture();
            assertThat(inbox("?type=FEEDBACK_REPLY").required("page").required("totalElements").asInt()).isZero();
            assertThat(inbox("?type=DELIVERY_FAILED").required("page").required("totalElements").asInt()).isEqualTo(1);
        }

        private static String keywordQuery(String keyword) {
            return "?keyword=" + URLEncoder.encode(keyword, StandardCharsets.UTF_8);
        }

        private JsonNode firstInboxItem(String query) throws Exception {
            return inbox(query).path("content").get(0);
        }
    }

    @Test
    @DisplayName("발송 제공자 실패는 커밋된 강의를 유지하고 재시도를 예약한다")
    void providerFailureDoesNotRollbackTheCommittedCatalogAndSchedulesRetry() throws Exception {

        simulatedProviderCall = true;
        given(emailSender.supports(NotificationChannel.EMAIL)).willReturn(true);
        doThrow(new NotificationProviderException(ErrorCode.EMAIL_SEND_ERROR, true,
                "isolated-provider-failure", 503, null))
                .when(emailSender).sendDelivery(any(), anyString(), anyString(), anyString(), eq(SEAT_ALERT_EMAIL_PATH));

        assertThat(http.post("/enable-email").statusCode()).isEqualTo(200);
        assertThat(http.post("/crawl").statusCode()).isEqualTo(200);

        HttpResponse<String> response = http.post("/dispatch");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(response.body()).path("claimed").asInt()).isEqualTo(1);
        verify(emailSender).sendDelivery(any(), anyString(), anyString(), anyString(), eq(SEAT_ALERT_EMAIL_PATH));
        JsonNode state = state();
        assertThat(state.path("current").asInt()).isEqualTo(59);
        assertThat(state.path("history").asInt()).isEqualTo(1);
        assertThat(state.path("success").asInt()).isEqualTo(1);
        assertThat(state.path("termSuccess").asInt()).isEqualTo(1);
        assertThat(state.path("outbox").asInt()).isEqualTo(1);
        assertThat(state.path("retryDeliveries").asInt()).isEqualTo(1);
    }

    @Test
    @DisplayName("관리자 재전송과 감사 기록은 함께 커밋된다")
    void administratorReplayAndAuditCommitTogether() throws Exception {

        long deliveryId = seedDeadLetterAndLoginAdmin();

        HttpResponse<String> response = http.apiPost("/api/v1/admin/notification-deliveries/" + deliveryId
                + "/replay", Map.of());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(state().path("pendingDeliveries").asInt()).isEqualTo(1);
        assertThat(state().path("audit").asInt()).isEqualTo(1);
    }

    @Test
    @DisplayName("감사 기록 저장 실패는 관리자 재전송도 롤백한다")
    void auditFailureRollsBackAdministratorReplay() throws Exception {

        long deliveryId = seedDeadLetterAndLoginAdmin();
        doThrow(new IllegalStateException("isolated audit failure")).when(audits).save(any());

        HttpResponse<String> response = http.apiPost("/api/v1/admin/notification-deliveries/" + deliveryId
                + "/replay", Map.of());

        assertThat(response.statusCode()).isEqualTo(500);
        JsonNode state = state();
        assertThat(state.path("pendingDeliveries").asInt()).isZero();
        assertThat(state.path("deadLetters").asInt()).isEqualTo(1);
        assertThat(state.path("audit").asInt()).isZero();
    }

    private long seedDeadLetterAndLoginAdmin() throws Exception {
        HttpResponse<String> seeded = http.post("/seed-dead-letter");
        assertThat(seeded.statusCode()).isEqualTo(200);
        assertThat(http.post("/login?admin=true").statusCode()).isEqualTo(200);
        http.refreshCsrf();
        return mapper.readTree(seeded.body()).path("deliveryId").asLong();
    }

    private void loginFixture() throws Exception {
        loginFixture("");
    }

    private void loginFixture(String query) throws Exception {
        http.refreshCsrf();
        assertThat(http.post("/login" + query).statusCode()).isEqualTo(200);
        http.refreshCsrf();
    }

    private void seedInbox(int events) throws Exception {
        assertThat(http.post("/seed-inbox?events=" + events).statusCode()).isEqualTo(200);
        for (int pass = 0; pass < 2; pass++) {
            HttpResponse<String> dispatch = http.post("/dispatch");
            assertThat(dispatch.statusCode()).isEqualTo(200);
            assertThat(mapper.readTree(dispatch.body()).path("claimed").asInt()).isZero();
        }
    }

    private JsonNode inbox(String query) throws Exception {
        HttpResponse<String> response = http.get(INBOX + query);
        assertThat(response.statusCode()).isEqualTo(200);
        return mapper.readTree(response.body());
    }

    private JsonNode seatAlerts(String query) throws Exception {
        String filters = query.isEmpty() ? "" : "&" + query.substring(1);
        return inbox("?view=SEAT_ALERTS" + filters);
    }

    private JsonNode firstSeatAlert(String query) throws Exception {
        return seatAlerts(query).path("content").get(0);
    }

    private void mutateInbox(String method, String path) throws Exception {
        assertThat(http.apiMutation(method, INBOX + path).statusCode()).isEqualTo(204);
    }

    private JsonNode search(Map<String, Object> criteria, int page) throws Exception {
        HttpResponse<String> response = http.apiPost("/api/v1/courses/search?page=" + page, criteria);
        assertThat(response.statusCode()).isEqualTo(200);
        return mapper.readTree(response.body());
    }

    private void assertCatalogRolledBack(JsonNode state) {
        assertThat(state.path("current").asInt()).isEqualTo(60);
        assertThat(state.path("history").asInt()).isZero();
        assertThat(state.path("outbox").asInt()).isZero();
        assertThat(state.path("success").asInt()).isZero();
        assertThat(state.path("termSuccess").asInt()).isZero();
    }

    private void assertWithdrawalRolledBack(JsonNode state, int activeSubscriptions) {
        assertThat(state.path("withdrawn").asInt()).isZero();
        assertThat(state.path("activeSubscriptions").asInt()).isEqualTo(activeSubscriptions);
        assertThat(state.path("activeFeedback").asInt()).isEqualTo(1);
        assertThat(state.path("devices").asInt()).isEqualTo(1);
    }

    private JsonNode state() throws Exception {
        HttpResponse<String> response = http.get(PREFIX + "/state");
        assertThat(response.statusCode()).isEqualTo(200);
        return mapper.readTree(response.body());
    }
}
