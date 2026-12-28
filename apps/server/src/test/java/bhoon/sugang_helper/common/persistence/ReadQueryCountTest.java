package bhoon.sugang_helper.common.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.when;

import bhoon.sugang_helper.academic.api.catalog.CourseSummary;
import bhoon.sugang_helper.academic.course.entity.Course;
import bhoon.sugang_helper.academic.course.entity.CourseSchedule;
import bhoon.sugang_helper.academic.course.enums.CourseDayOfWeek;
import bhoon.sugang_helper.academic.course.repository.CourseRepository;
import bhoon.sugang_helper.academic.course.service.CourseCatalogQueryService;
import bhoon.sugang_helper.academic.course.service.CourseReviewCatalogService;
import bhoon.sugang_helper.academic.review.dto.response.CourseEmojiReviewResponse;
import bhoon.sugang_helper.academic.review.entity.CourseEmojiReview;
import bhoon.sugang_helper.academic.review.service.CourseEmojiReviewService;
import bhoon.sugang_helper.audit.api.AuditRecorder;
import bhoon.sugang_helper.common.api.cache.RedisAccess;
import bhoon.sugang_helper.common.api.storage.FileStorage;
import bhoon.sugang_helper.identity.api.users.CurrentUserQuery;
import bhoon.sugang_helper.identity.api.users.UserAccountQuery;
import bhoon.sugang_helper.identity.api.users.UserDisplayNames;
import bhoon.sugang_helper.identity.api.users.UserIdentity;
import bhoon.sugang_helper.planning.timetable.dto.response.TimetableResponse;
import bhoon.sugang_helper.planning.timetable.entity.Timetable;
import bhoon.sugang_helper.planning.timetable.entity.TimetableEntry;
import bhoon.sugang_helper.planning.timetable.service.TimetableService;
import bhoon.sugang_helper.seatalert.api.NotificationChannel;
import bhoon.sugang_helper.seatalert.api.NotificationPublications;
import bhoon.sugang_helper.seatalert.notification.dto.response.AdminNotificationDeliveryResponse;
import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationDelivery;
import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationOutbox;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationOutboxRepository;
import bhoon.sugang_helper.seatalert.notification.service.AdminNotificationDeliveryService;
import bhoon.sugang_helper.support.feedback.dto.response.FeedbackResponse;
import bhoon.sugang_helper.support.feedback.entity.Feedback;
import bhoon.sugang_helper.support.feedback.entity.FeedbackAttachment;
import bhoon.sugang_helper.support.feedback.entity.FeedbackReply;
import bhoon.sugang_helper.support.feedback.enums.FeedbackType;
import bhoon.sugang_helper.support.feedback.repository.FeedbackAttachmentRepository;
import bhoon.sugang_helper.support.feedback.service.FeedbackMetadataNormalizer;
import bhoon.sugang_helper.support.feedback.service.FeedbackService;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@DataJpaTest(showSql = false)
@Import({CourseEmojiReviewService.class, CourseReviewCatalogService.class, CourseCatalogQueryService.class,
        TimetableService.class, FeedbackService.class, AdminNotificationDeliveryService.class,
        QueryCountSupport.Configuration.class})
class ReadQueryCountTest {

    private static final Logger log = LoggerFactory.getLogger(ReadQueryCountTest.class);
    private static final long USER_ID = 7L;
    private static final String COURSE_KEY = "query-course";

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private FeedbackAttachmentRepository attachmentRepository;

    @Autowired
    private SeatNotificationOutboxRepository outboxRepository;

    @Autowired
    private CourseEmojiReviewService emojiService;

    @Autowired
    private CourseCatalogQueryService courseService;

    @Autowired
    private TimetableService timetableService;

    @Autowired
    private FeedbackService feedbackService;

    @Autowired
    private AdminNotificationDeliveryService deliveryService;

    @Autowired
    private QueryCountSupport sqlCounter;

    @MockitoBean
    private CurrentUserQuery currentUser;

    @MockitoBean
    private AuditRecorder auditRecorder;

    @MockitoBean
    private UserAccountQuery userAccountQuery;

    @MockitoBean
    private UserDisplayNames userDisplayNames;

    @MockitoBean
    private FileStorage fileStorage;

    @MockitoBean
    private RedisAccess redisAccess;

    @MockitoBean
    private FeedbackMetadataNormalizer feedbackMetadataNormalizer;

    @MockitoBean
    private NotificationPublications notificationPublications;

    @BeforeEach
    void stubCurrentUser() {
        UserIdentity user = new UserIdentity(USER_ID, false);
        when(currentUser.requireCurrentUser()).thenReturn(user);
        when(currentUser.findCurrentUser()).thenReturn(Optional.of(user));
    }

    @AfterEach
    void stopCounting() {
        sqlCounter.reset();
    }

    @Test
    @DisplayName("이모지 통계는 반응 수와 내 반응을 정렬 순서대로 반환한다")
    void emojiStats() {

        saveCourse(COURSE_KEY);
        saveEmoji(USER_ID, "A");
        saveEmoji(8L, "A");
        saveEmoji(8L, "B");
        saveEmoji(9L, "C");


        startCounting();
        var results = emojiService.getCourseEmojiStats(COURSE_KEY);


        assertThat(results).extracting(CourseEmojiReviewResponse::emoji, CourseEmojiReviewResponse::count,
                CourseEmojiReviewResponse::isMine)
                .containsExactly(tuple("A", 2L, true), tuple("B", 1L, false), tuple("C", 1L, false));
        assertReadQueryCount("emoji", 2);
    }

    @ParameterizedTest
    @ValueSource(ints = {10, 21, 100})
    @DisplayName("강좌 묶음 조회는 데이터 규모에 관계없이 모든 강좌의 시간표를 한 번에 반환한다")
    void courseSchedules(int size) {

        List<String> keys = IntStream.range(0, size).mapToObj(i -> "schedule-" + i).toList();
        for (String key : keys) {
            Course course = saveCourse(key);
            course.addSchedule(new CourseSchedule(CourseDayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(10, 0)));
        }


        startCounting();
        List<CourseSummary> results = courseService.findByCourseKeyIn(keys);


        assertThat(results).extracting(CourseSummary::courseKey).containsExactlyInAnyOrderElementsOf(keys);
        assertThat(results).allSatisfy(course -> assertThat(course.schedules()).hasSize(1));
        assertReadQueryCount("course-schedules", 1);
    }

    @Test
    @DisplayName("시간표 목록은 비어 있는 시간표와 등록 강좌 수를 반환한다")
    void timetableCounts() {

        Timetable filled = Timetable.builder().userId(USER_ID).name("수강 시간표").isPrimary(true).build();
        filled.addEntry(TimetableEntry.builder().courseKey(COURSE_KEY).build());
        entityManager.persist(filled);
        entityManager.persist(Timetable.builder().userId(USER_ID).name("빈 시간표").build());


        startCounting();
        var results = timetableService.getMyTimetables();


        assertThat(results).extracting(TimetableResponse::getName, TimetableResponse::getCourseCount)
                .containsExactlyInAnyOrder(tuple("수강 시간표", 1L), tuple("빈 시간표", 0L));
        assertReadQueryCount("timetable-list", 1);
    }

    @Test
    @DisplayName("문의 목록은 활성 답변 여부와 페이지 총건수를 유지한다")
    void feedbackList() {

        Feedback first = saveFeedback("답변 있음");
        Feedback second = saveFeedback("삭제된 답변만 있음");
        Feedback third = saveFeedback("답변 없음");
        entityManager.persist(new FeedbackReply(first, 8L, "답변"));
        FeedbackReply deleted = new FeedbackReply(second, 8L, "삭제 답변");
        deleted.delete();
        entityManager.persist(deleted);
        Feedback hidden = saveFeedback("삭제 문의");
        hidden.delete();


        startCounting();
        var results = feedbackService.getMyFeedbacksForCurrentUser(PageRequest.of(0, 3, Sort.by("id")));


        assertThat(results.getTotalElements()).isEqualTo(3);
        assertThat(results.getContent()).extracting(FeedbackResponse::id, FeedbackResponse::hasReplies)
                .containsExactly(tuple(first.getId(), true), tuple(second.getId(), false), tuple(third.getId(), false));
        assertReadQueryCount("feedback-list", 2);
    }

    @Test
    @DisplayName("첨부파일은 현재 문의의 작성자만 한 번의 조회로 확인하고 삭제 문의는 제외한다")
    void attachmentJoinsOnlyItsActiveFeedback() {

        Feedback active = saveFeedback("공개 중인 문의");
        Feedback deleted = saveFeedback("삭제 문의");
        FeedbackAttachment activeAttachment = saveAttachment(active);
        FeedbackAttachment deletedAttachment = saveAttachment(deleted);
        deleted.delete();


        startCounting();
        var attachment = attachmentRepository.findByIdAndFeedbackId(activeAttachment.getId(), active.getId());


        assertThat(attachment).get().extracting(item -> item.getFeedback().getUserId()).isEqualTo(USER_ID);
        assertReadQueryCount("feedback-attachment", 1);
        assertThat(attachmentRepository.findByIdAndFeedbackId(activeAttachment.getId(), deleted.getId())).isEmpty();
        assertThat(attachmentRepository.findByIdAndFeedbackId(deletedAttachment.getId(), deleted.getId())).isEmpty();
    }

    @Test
    @DisplayName("관리자 발송 실패 목록은 다른 대기 항목에 속한 강좌 정보를 페이지 순서대로 반환한다")
    void deliveryList() {

        saveDeadLetter("older-course", LocalDateTime.of(2026, 11, 10, 9, 0));
        saveDeadLetter("newer-course", LocalDateTime.of(2026, 11, 10, 10, 0));


        startCounting();
        var results = deliveryService.getDeadLetters(PageRequest.of(0, 2));


        assertThat(results.getTotalElements()).isEqualTo(2);
        assertThat(results.getContent()).extracting(AdminNotificationDeliveryResponse::courseKey)
                .containsExactly("newer-course", "older-course");
        assertReadQueryCount("delivery-list", 2);
    }

    private void startCounting() {
        entityManager.flush();
        entityManager.clear();
        sqlCounter.start();
    }

    private void assertReadQueryCount(String path, long maxSelects) {
        QueryCountSupport.Counts counts = sqlCounter.stop();
        log.info("QUERY_COUNT {} {}", path, counts);
        assertThat(counts.selects()).as(path).isPositive().isLessThanOrEqualTo(maxSelects);
        assertThat(counts.writes()).as(path).isZero();
        assertThat(counts.other()).as(path).isZero();
    }

    private Course saveCourse(String key) {
        return courseRepository.save(Course.builder().courseKey(key).subjectCode(key).name(key)
                .classNumber("1").capacity(30).current(0).academicYear("2026").semester("U211600010")
                .build());
    }

    private void saveEmoji(long userId, String emoji) {
        entityManager.persist(CourseEmojiReview.builder().courseKey(COURSE_KEY).userId(userId).emoji(emoji).build());
    }

    private Feedback saveFeedback(String title) {
        Feedback feedback = Feedback.builder().userId(USER_ID).type(FeedbackType.BUG).title(title).content(title).build();
        entityManager.persist(feedback);
        return feedback;
    }

    private FeedbackAttachment saveAttachment(Feedback feedback) {
        return attachmentRepository.save(FeedbackAttachment.builder().feedback(feedback).fileUrl("/uploads/fixture.png")
                .originalName("fixture.png").build());
    }

    private void saveDeadLetter(String courseKey, LocalDateTime at) {
        SeatNotificationOutbox outbox = saveOutbox(courseKey);
        SeatNotificationDelivery delivery = SeatNotificationDelivery.builder().outbox(outbox).userId(USER_ID)
                .channel(NotificationChannel.EMAIL).build();
        delivery.markFailure("N001", 1, at, at);
        entityManager.persist(delivery);
    }

    private SeatNotificationOutbox saveOutbox(String courseKey) {
        return outboxRepository.save(SeatNotificationOutbox.builder().courseKey(courseKey).courseName(courseKey)
                .previousSeats(0).currentSeats(1).build());
    }

}
