package bhoon.sugang_helper.academic.course.service;

import bhoon.sugang_helper.academic.review.service.CourseReviewQueryService;
import bhoon.sugang_helper.academic.crawling.service.CrawlerCourseSearchContextProvider;
import bhoon.sugang_helper.academic.course.dto.request.CourseSearchCondition;
import bhoon.sugang_helper.academic.course.dto.result.CourseSearchContext;
import bhoon.sugang_helper.academic.course.dto.criteria.CourseSearchCriteria;
import bhoon.sugang_helper.academic.course.dto.response.CourseDetailResponse;
import bhoon.sugang_helper.academic.course.dto.response.CourseResponse;
import bhoon.sugang_helper.academic.course.entity.Course;
import bhoon.sugang_helper.academic.course.repository.CourseRepository;
import bhoon.sugang_helper.academic.course.repository.CourseSearchReadRepository;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.common.api.web.PageableGuard;
import bhoon.sugang_helper.identity.api.users.CurrentUserQuery;
import bhoon.sugang_helper.academic.crawling.entity.CrawlerTermSuccess;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CourseService {

    private final CourseRepository courseRepository;
    private final CourseSearchReadRepository courseSearchReadRepository;
    private final CurrentUserQuery currentUserQuery;
    private final CourseReviewQueryService courseReviewQuery;

    private final CrawlerCourseSearchContextProvider searchContextProvider;

    public Slice<CourseResponse> searchCourses(CourseSearchCondition condition, Pageable pageable) {
        condition.validateSearchValues();
        CourseSearchContext context = searchContextProvider.getCurrentContext();
        Long userId = condition.getUserId();
        if (Boolean.TRUE.equals(condition.getIsWishedOnly())) {
            userId = currentUserQuery.requireCurrentUser().id();
        }
        CourseSearchCriteria criteria = condition.toCriteria(userId);
        Slice<Course> courses = courseSearchReadRepository.searchCourses(criteria, PageableGuard.requireBounded(pageable));
        Set<String> termKeys = courses.getContent().stream().map(CourseService::termKey).collect(Collectors.toSet());
        Map<String, LocalDateTime> lastSuccessByTerm = searchContextProvider.findLastSuccessByTerms(termKeys);
        return courses.map(course -> CourseResponse.from(
                course, context.year(), context.semester().getCode(), lastSuccessByTerm.get(termKey(course))));
    }

    public CourseDetailResponse getCourse(String courseKey) {
        Course course = courseRepository.findWithSchedulesByCourseKey(courseKey)
                .orElseThrow(() -> new CustomException(ErrorCode.NOT_FOUND, "강의를 찾을 수 없습니다: " + courseKey));
        CourseSearchContext context = searchContextProvider.getCurrentContext();
        boolean isReviewed = currentUserQuery.findCurrentUser()
                .map(user -> courseReviewQuery.hasReviewByUser(
                        course.getCourseKey(), course.getSubjectCode(), course.getProfessor(), user.id()))
                .orElse(false);

        String termKey = termKey(course);
        LocalDateTime lastSuccess = searchContextProvider.findLastSuccessByTerms(Set.of(termKey)).get(termKey);
        return CourseDetailResponse.from(
                course, context.year(), context.semester().getCode(), isReviewed, lastSuccess);
    }

    private static String termKey(Course course) {
        return CrawlerTermSuccess.keyOf(course.getAcademicYear(), course.getSemester());
    }
}
