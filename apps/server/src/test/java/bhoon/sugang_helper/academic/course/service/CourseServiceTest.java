package bhoon.sugang_helper.academic.course.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

import bhoon.sugang_helper.academic.course.dto.criteria.CourseSearchCriteria;
import bhoon.sugang_helper.academic.course.dto.request.CourseSearchCondition;
import bhoon.sugang_helper.academic.course.dto.response.CourseDetailResponse;
import bhoon.sugang_helper.academic.course.dto.response.CourseResponse;
import bhoon.sugang_helper.academic.course.dto.result.CourseSearchContext;
import bhoon.sugang_helper.academic.course.entity.Course;
import bhoon.sugang_helper.academic.course.enums.SemesterType;
import bhoon.sugang_helper.academic.course.repository.CourseRepository;
import bhoon.sugang_helper.academic.course.repository.CourseSearchReadRepository;
import bhoon.sugang_helper.academic.crawling.service.CrawlerCourseSearchContextProvider;
import bhoon.sugang_helper.academic.review.service.CourseReviewQueryService;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.identity.api.users.UserIdentity;
import bhoon.sugang_helper.identity.user.service.UserIdentityQueryService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.SliceImpl;

@ExtendWith(MockitoExtension.class)
class CourseServiceTest {

    private static final String COURSE_KEY = "CK1";
    private static final String COURSE_NAME = "Test Course";
    private static final String SUBJECT_CODE = "CSE101";
    private static final String PROFESSOR = "김교수";
    private static final String ACADEMIC_YEAR = "2026";
    private static final String SEMESTER = "U211600010";

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private CourseSearchReadRepository courseSearchReadRepository;

    @Mock
    private UserIdentityQueryService userIdentityQuery;

    @Mock
    private CourseReviewQueryService courseReviewQuery;

    @Mock
    private CrawlerCourseSearchContextProvider searchContextProvider;

    private CourseService courseService;

    @BeforeEach
    void setUp() {
        courseService = new CourseService(courseRepository, courseSearchReadRepository,
                userIdentityQuery, courseReviewQuery, searchContextProvider);
    }

    private Course createCourse() {
        return Course.builder()
                .courseKey(COURSE_KEY)
                .subjectCode(SUBJECT_CODE)
                .name(COURSE_NAME)
                .professor(PROFESSOR)
                .capacity(50)
                .current(10)
                .averageRating(4.0f)
                .reviewCount(10)
                .academicYear(ACADEMIC_YEAR)
                .semester(SEMESTER)
                .build();
    }

    private void mockSearchContext() {
        given(searchContextProvider.getCurrentContext())
                .willReturn(new CourseSearchContext(ACADEMIC_YEAR, SemesterType.fromCode(SEMESTER)));
    }

    @Test
    @DisplayName("조건으로 과목 검색 성공")
    void searchCourses_success() {

        CourseSearchCondition condition = CourseSearchCondition.builder()
                .name("테스트")
                .build();
        Course course = createCourse();

        given(courseSearchReadRepository.searchCourses(any(CourseSearchCriteria.class), any(Pageable.class)))
                .willReturn(new SliceImpl<>(List.of(course)));
        mockSearchContext();


        Slice<CourseResponse> responses = courseService.searchCourses(condition, PageRequest.of(0, 10));


        assertThat(responses.getContent()).hasSize(1);
        assertThat(responses.getContent().get(0).getName()).isEqualTo(COURSE_NAME);
    }

    @Test
    @DisplayName("강좌 상세 조회 성공")
    void getCourse_success() {

        Course course = createCourse();
        given(courseRepository.findWithSchedulesByCourseKey(COURSE_KEY)).willReturn(Optional.of(course));
        mockSearchContext();


        CourseDetailResponse response = courseService.getCourse(COURSE_KEY);


        assertThat(response.getName()).isEqualTo(COURSE_NAME);
    }

    @Test
    @DisplayName("다른 학기만 수집했다면 조회한 학기의 미기록 시각을 비워 둔다")
    void doesNotUseGlobalCrawlTimeForUnrecordedTerm() {
        Course course = createCourse();
        given(courseRepository.findWithSchedulesByCourseKey(COURSE_KEY)).willReturn(Optional.of(course));
        given(searchContextProvider.getCurrentContext())
                .willReturn(new CourseSearchContext(ACADEMIC_YEAR, SemesterType.SECOND_SEMESTER));

        assertThat(courseService.getCourse(COURSE_KEY).getLastCrawledAt()).isNull();
        verify(searchContextProvider).findLastSuccessByTerms(Set.of(ACADEMIC_YEAR + ":" + SEMESTER));
    }

    @Test
    @DisplayName("기본 수집 대상과 다른 강의 상세에는 조회 강의 학기의 성공 시각을 표시한다")
    void detailUsesCourseTermInsteadOfDefaultTarget() {
        Course course = createCourse();
        LocalDateTime courseUpdate = LocalDateTime.of(2026, 12, 19, 9, 0);
        given(courseRepository.findWithSchedulesByCourseKey(COURSE_KEY)).willReturn(Optional.of(course));
        given(searchContextProvider.getCurrentContext())
                .willReturn(new CourseSearchContext(ACADEMIC_YEAR, SemesterType.SECOND_SEMESTER));
        given(searchContextProvider.findLastSuccessByTerms(Set.of(ACADEMIC_YEAR + ":" + SEMESTER)))
                .willReturn(Map.of(ACADEMIC_YEAR + ":" + SEMESTER, courseUpdate));

        CourseDetailResponse response = courseService.getCourse(COURSE_KEY);

        assertThat(response.getLastCrawledAt()).isEqualTo(courseUpdate);
        assertThat(response.getIsSubscribable()).isFalse();
    }

    @Test
    @DisplayName("검색 결과는 학기별 마지막 수집 시각을 한 번의 조회로 가져온다")
    void searchUsesEachReturnedTermAndBatchesLookup() {
        Course firstTerm = createCourse();
        String secondTermCode = SemesterType.SECOND_SEMESTER.getCode();
        Course secondTerm = Course.builder().courseKey("CK2").academicYear(ACADEMIC_YEAR)
                .semester(secondTermCode).capacity(50).current(10).build();
        LocalDateTime firstUpdate = LocalDateTime.of(2026, 12, 19, 9, 0);
        LocalDateTime secondUpdate = firstUpdate.plusHours(1);
        String firstKey = ACADEMIC_YEAR + ":" + SEMESTER;
        String secondKey = ACADEMIC_YEAR + ":" + secondTermCode;
        Pageable page = PageRequest.of(0, 10);
        mockSearchContext();
        given(courseSearchReadRepository.searchCourses(any(CourseSearchCriteria.class), any(Pageable.class)))
                .willReturn(new SliceImpl<>(List.of(firstTerm, secondTerm), page, true));
        given(searchContextProvider.findLastSuccessByTerms(Set.of(firstKey, secondKey)))
                .willReturn(Map.of(firstKey, firstUpdate, secondKey, secondUpdate));

        Slice<CourseResponse> responses = courseService.searchCourses(
                CourseSearchCondition.builder().name("테스트").build(), page);

        assertThat(responses.hasNext()).isTrue();
        assertThat(responses.getContent()).extracting(CourseResponse::getLastCrawledAt)
                .containsExactly(firstUpdate, secondUpdate);
        verify(searchContextProvider).findLastSuccessByTerms(Set.of(firstKey, secondKey));
    }

    @Test
    @DisplayName("강좌 상세 조회 실패 - 존재하지 않는 강좌")
    void getCourse_notFound_throwsException() {

        String invalidCourseKey = "NOT_FOUND";
        given(courseRepository.findWithSchedulesByCourseKey(invalidCourseKey)).willReturn(Optional.empty());


        assertThatThrownBy(() -> courseService.getCourse(invalidCourseKey))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.NOT_FOUND);
    }

    @Test
    @DisplayName("강좌 상세 조회 성공 - 로그인 상태")
    void getCourse_withLogin() {

        Long userId = 1L;
        UserIdentity user = new UserIdentity(userId, false);
        Course course = createCourse();
        given(courseRepository.findWithSchedulesByCourseKey(COURSE_KEY)).willReturn(Optional.of(course));
        given(userIdentityQuery.findCurrentUser()).willReturn(Optional.of(user));
        given(courseReviewQuery.hasReviewByUser(COURSE_KEY, SUBJECT_CODE, PROFESSOR, userId)).willReturn(true);
        mockSearchContext();


        CourseDetailResponse response = courseService.getCourse(COURSE_KEY);


        assertThat(response).isNotNull();
        assertThat(response.getCourseKey()).isEqualTo(COURSE_KEY);
        assertThat(response.getIsReviewed()).isTrue();
    }
}
