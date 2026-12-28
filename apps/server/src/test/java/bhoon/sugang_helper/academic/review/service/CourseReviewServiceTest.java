package bhoon.sugang_helper.academic.review.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import bhoon.sugang_helper.academic.course.dto.result.CourseReference;
import bhoon.sugang_helper.academic.course.service.CourseReviewCatalogService;
import bhoon.sugang_helper.academic.review.dto.request.ReviewCreateRequest;
import bhoon.sugang_helper.academic.review.dto.request.ReviewUpdateRequest;
import bhoon.sugang_helper.academic.review.dto.response.ReviewResponse;
import bhoon.sugang_helper.academic.review.dto.result.CourseReviewStats;
import bhoon.sugang_helper.academic.review.entity.CourseReview;
import bhoon.sugang_helper.academic.review.repository.CourseReviewRepository;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.identity.api.users.UserIdentity;
import bhoon.sugang_helper.identity.user.service.UserIdentityQueryService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CourseReviewServiceTest {

    private static final String COURSE_KEY = "C1";
    private static final String SUBJECT_CODE = "CSE101";
    private static final String PROFESSOR = "김교수";
    private static final Long USER_ID = 1L;
    private static final Long OTHER_USER_ID = 2L;
    private static final Long REVIEW_ID = 100L;

    @InjectMocks
    private CourseReviewService reviewService;

    @Mock
    private CourseReviewRepository reviewRepository;

    @Mock
    private CourseReviewCatalogService courseReviewCatalog;

    @Mock
    private UserIdentityQueryService userIdentityQuery;

    @BeforeEach
    void setUp() {
        when(userIdentityQuery.requireCurrentUser()).thenReturn(new UserIdentity(USER_ID, false));
    }

    @Test
    @DisplayName("입력한 강의 키의 대소문자가 달라도 조회한 강의의 키로 리뷰를 저장한다")
    void savesCanonicalCourseKey() {
        CourseReference course = new CourseReference(COURSE_KEY, SUBJECT_CODE, PROFESSOR);
        when(courseReviewCatalog.findByCourseKeyForUpdate("c1")).thenReturn(Optional.of(course));
        when(courseReviewCatalog.findReviewCourseKeys(course)).thenReturn(List.of(COURSE_KEY));
        when(reviewRepository.saveAndFlush(any(CourseReview.class))).thenAnswer(call -> call.getArgument(0));
        when(reviewRepository.findStatsByCourseKeys(List.of(COURSE_KEY))).thenReturn(new CourseReviewStats(5.0, 1L));

        ReviewResponse response = reviewService.createReview("c1", new ReviewCreateRequest(5));

        assertThat(response.courseKey()).isEqualTo(COURSE_KEY);
    }

    @Test
    @DisplayName("없는 강의에는 리뷰를 작성할 수 없다")
    void rejectsMissingCourse() {
        when(courseReviewCatalog.findByCourseKeyForUpdate(COURSE_KEY)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> reviewService.createReview(COURSE_KEY, new ReviewCreateRequest(5)))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.NOT_FOUND);
    }

    @Test
    @DisplayName("다른 사용자의 리뷰를 수정할 수 없다")
    void rejectsAnotherUsersReview() {
        CourseReview review = CourseReview.builder().courseKey(COURSE_KEY).userId(OTHER_USER_ID).rating(5).build();
        when(reviewRepository.findById(REVIEW_ID)).thenReturn(Optional.of(review));

        assertThatThrownBy(() -> reviewService.updateReview(REVIEW_ID, new ReviewUpdateRequest(2)))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.REVIEW_UNAUTHORIZED);
    }
}
