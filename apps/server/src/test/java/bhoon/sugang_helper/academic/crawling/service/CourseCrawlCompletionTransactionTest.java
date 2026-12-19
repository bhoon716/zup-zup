package bhoon.sugang_helper.academic.crawling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import bhoon.sugang_helper.academic.course.dto.external.ParsedCourse;
import bhoon.sugang_helper.academic.course.entity.Course;
import bhoon.sugang_helper.academic.course.repository.CourseRepository;
import bhoon.sugang_helper.academic.course.repository.CourseSeatHistoryRepository;
import bhoon.sugang_helper.academic.course.service.CourseCatalogSynchronizationService;
import bhoon.sugang_helper.academic.crawling.entity.CrawlerTermSuccess;
import bhoon.sugang_helper.academic.crawling.repository.CrawlerStatusRepository;
import bhoon.sugang_helper.academic.crawling.repository.CrawlerTermSuccessRepository;
import bhoon.sugang_helper.academic.events.SeatOpenedEvent;
import bhoon.sugang_helper.common.alert.SlackAlertService;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationOutboxRepository;
import bhoon.sugang_helper.seatalert.notification.service.SeatNotificationOutboxService;
import bhoon.sugang_helper.seatalert.notification.service.SeatOpenedListener;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@DataJpaTest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({CourseCatalogSynchronizationService.class, CourseCrawlCompletionService.class,
        CrawlerRunStateService.class, CrawlerFailurePersistenceService.class,
        SeatNotificationOutboxService.class, SeatOpenedListener.class})
class CourseCrawlCompletionTransactionTest {

    private static final String COURSE_KEY = "2026:U211600010:COMP101:01";
    private static final String COURSE_NAME = "컴퓨터프로그래밍";
    private static final String YEAR = "2026";
    private static final String FIRST_SEMESTER = "U211600010";

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private CourseCrawlCompletionService completionService;

    @Autowired
    private SeatNotificationOutboxService outboxService;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private CourseSeatHistoryRepository courseSeatHistoryRepository;

    @Autowired
    private CrawlerStatusRepository crawlerStatusRepository;

    @Autowired
    private CrawlerTermSuccessRepository crawlerTermSuccessRepository;

    @MockitoSpyBean
    private SeatNotificationOutboxRepository outboxRepository;

    @MockitoBean
    private MeterRegistry meterRegistry;

    @MockitoBean
    private SlackAlertService slackAlertService;

    @BeforeEach
    void clearData() {
        outboxRepository.findAll().forEach(outboxRepository::delete);
        courseSeatHistoryRepository.findAll().forEach(courseSeatHistoryRepository::delete);
        courseRepository.findAll().forEach(courseRepository::delete);
        crawlerStatusRepository.findAll().forEach(crawlerStatusRepository::delete);
        crawlerTermSuccessRepository.deleteAll();
    }

    @Test
    @DisplayName("강의 반영, 좌석 이력, 크롤링 성공 상태와 알림 outbox가 함께 커밋된다")
    void commitsCatalogStateCrawlerStatusAndNotificationOutboxTogether() {

        courseRepository.saveAndFlush(fullCourse());


        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                completionService.complete(YEAR, FIRST_SEMESTER, List.of(parsedCourseWithAvailableSeat())));

        Course updated = courseRepository.findByCourseKey(COURSE_KEY).orElseThrow();


        assertThat(updated.getCurrent()).isEqualTo(59);
        assertThat(courseSeatHistoryRepository.count()).isEqualTo(1);
        assertThat(crawlerStatusRepository.findById(1L))
                .hasValueSatisfying(status -> assertThat(status.getLastSuccessAt()).isNotNull());
        assertThat(crawlerTermSuccessRepository.findById("2026:U211600010"))
                .hasValueSatisfying(term -> assertThat(term.getLastSuccessAt()).isEqualTo(
                        crawlerStatusRepository.findById(1L).orElseThrow().getLastSuccessAt()));
        assertThat(outboxRepository.findAll()).singleElement().satisfies(outbox -> {
            assertThat(outbox.getCourseKey()).isEqualTo(COURSE_KEY);
            assertThat(outbox.getCourseName()).isEqualTo(COURSE_NAME);
            assertThat(outbox.getProfessor()).isEqualTo("김교수");
            assertThat(outbox.getPreviousSeats()).isZero();
            assertThat(outbox.getCurrentSeats()).isEqualTo(1);
        });
    }

    @Test
    @DisplayName("동기화 트랜잭션이 롤백되면 강의, 좌석 이력, 성공 상태와 알림 outbox가 남지 않는다")
    void rollsBackCatalogStateCrawlerStatusAndNotificationOutboxTogether() {

        courseRepository.saveAndFlush(fullCourse());


        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            completionService.complete(YEAR, FIRST_SEMESTER, List.of(parsedCourseWithAvailableSeat()));
            status.setRollbackOnly();
        });


        Course unchanged = courseRepository.findByCourseKey(COURSE_KEY).orElseThrow();
        assertThat(unchanged.getCurrent()).isEqualTo(60);
        assertThat(courseSeatHistoryRepository.count()).isZero();
        assertThat(crawlerStatusRepository.findById(1L)).isEmpty();
        assertThat(crawlerTermSuccessRepository.count()).isZero();
        assertThat(outboxRepository.count()).isZero();
    }

    @Test
    @DisplayName("다른 학기 성공과 같은 학기 롤백은 기록된 학기별 시각을 바꾸지 않는다")
    void preservesRecordedTermTimeWhenAnotherTermSucceedsOrTheSameTermRollsBack() {
        LocalDateTime firstTermTime = LocalDateTime.of(2000, 1, 1, 9, 0);
        crawlerTermSuccessRepository.saveAndFlush(new CrawlerTermSuccess(YEAR, FIRST_SEMESTER, firstTermTime));

        completionService.complete(YEAR, "U211600020",
                List.of(parsedCourse("second-term-course", 59, "U211600020")));
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            completionService.complete(YEAR, FIRST_SEMESTER, List.of(parsedCourseWithAvailableSeat()));
            status.setRollbackOnly();
        });

        assertThat(crawlerTermSuccessRepository.findById("2026:U211600010"))
                .hasValueSatisfying(result -> assertThat(result.getLastSuccessAt()).isEqualTo(firstTermTime));
        LocalDateTime committedTime = crawlerStatusRepository.findById(1L).orElseThrow().getLastSuccessAt();
        assertThat(crawlerTermSuccessRepository.findById("2026:U211600020"))
                .hasValueSatisfying(result -> assertThat(result.getLastSuccessAt()).isEqualTo(committedTime));
    }

    @Test
    @DisplayName("이미 기록된 학기의 재수집 성공은 기존 시각을 갱신한다")
    void updatesRecordedTermWhenTheSameTermSucceedsAgain() {
        LocalDateTime previous = LocalDateTime.of(2000, 1, 1, 9, 0);
        crawlerTermSuccessRepository.saveAndFlush(new CrawlerTermSuccess(YEAR, FIRST_SEMESTER, previous));

        completionService.complete(YEAR, FIRST_SEMESTER, List.of(parsedCourseWithAvailableSeat()));

        LocalDateTime committedTime = crawlerStatusRepository.findById(1L).orElseThrow().getLastSuccessAt();
        assertThat(committedTime).isAfter(previous);
        assertThat(crawlerTermSuccessRepository.findAll()).singleElement()
                .satisfies(result -> assertThat(result.getLastSuccessAt()).isEqualTo(committedTime));
    }

    @Test
    @DisplayName("비어 있거나 다른 학기의 결과는 성공으로 기록하지 않는다")
    void rejectsEmptyAndMismatchedResultsBeforeSavingAnything() {
        assertThatThrownBy(() -> completionService.complete(YEAR, FIRST_SEMESTER, List.of()))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.CRAWLER_PARSING_ERROR);
        assertThatThrownBy(() -> completionService.complete(YEAR, "U211600020",
                List.of(parsedCourseWithAvailableSeat())))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.CRAWLER_PARSING_ERROR);
        assertThat(crawlerStatusRepository.count()).isZero();
        assertThat(crawlerTermSuccessRepository.count()).isZero();
        assertThat(courseRepository.count()).isZero();
    }

    @Test
    @DisplayName("다음 청크의 outbox 저장이 실패하면 앞 청크에 저장한 강의와 좌석 이력도 롤백한다")
    void outboxFailureRollsBackPreviouslyWrittenChunksAndCrawlerSuccess() {

        courseRepository.saveAndFlush(fullCourse());
        List<ParsedCourse> courses = new ArrayList<>();
        for (int index = 0; index < 500; index++) {
            courses.add(parsedCourse("new-course-" + index, 59));
        }
        courses.add(parsedCourseWithAvailableSeat());
        doThrow(new IllegalStateException("outbox write failed")).when(outboxRepository).save(any());


        assertThatThrownBy(() -> completionService.complete(YEAR, FIRST_SEMESTER, courses))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("outbox write failed");
        assertThat(courseRepository.count()).isEqualTo(1);
        assertThat(courseRepository.findByCourseKey(COURSE_KEY).orElseThrow().getCurrent()).isEqualTo(60);
        assertThat(courseSeatHistoryRepository.count()).isZero();
        assertThat(crawlerStatusRepository.findById(1L)).isEmpty();
        assertThat(crawlerTermSuccessRepository.count()).isZero();
        assertThat(outboxRepository.count()).isZero();
    }

    @Test
    @DisplayName("강의 트랜잭션 밖에서는 Outbox 저장을 거부한다")
    void rejectsEnqueueOutsideTheCatalogTransaction() {

        SeatOpenedEvent event = new SeatOpenedEvent(COURSE_KEY, COURSE_NAME, "김교수", 0, 1);


        assertThatThrownBy(() -> outboxService.enqueue(event))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(outboxRepository.count()).isZero();
    }

    private Course fullCourse() {
        return Course.builder()
                .courseKey(COURSE_KEY)
                .subjectCode("COMP101")
                .name(COURSE_NAME)
                .classNumber("01")
                .professor("김교수")
                .capacity(60)
                .current(60)
                .academicYear(YEAR)
                .semester(FIRST_SEMESTER)
                .build();
    }

    private ParsedCourse parsedCourseWithAvailableSeat() {
        return parsedCourse(COURSE_KEY, 59);
    }

    private ParsedCourse parsedCourse(String courseKey, int current) {
        return parsedCourse(courseKey, current, FIRST_SEMESTER);
    }

    private ParsedCourse parsedCourse(String courseKey, int current, String semester) {
        return new ParsedCourse(
                courseKey,
                "COMP101",
                null,
                COURSE_NAME,
                "01",
                "김교수",
                60,
                current,
                null,
                YEAR,
                semester,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                List.of());
    }
}
