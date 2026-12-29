package bhoon.sugang_helper.academic.course.dto.criteria;

import bhoon.sugang_helper.academic.course.enums.TargetGrade;
import java.util.Arrays;
import java.util.List;
import lombok.Builder;
import org.springframework.util.StringUtils;

@Builder
public record CourseSearchCriteria(
        String name,
        String keyword,
        String professor,
        String subjectCode,
        String academicYear,
        String semester,
        List<String> classifications,
        String department,
        List<String> gradingMethods,
        List<String> lectureLanguages,
        Boolean isAvailableOnly,
        String dayOfWeek,
        List<CourseSelectedSchedule> selectedSchedules,
        List<String> credits,
        Integer lectureHours,
        Integer minLectureHours,
        String generalCategory,
        String generalDetail,
        Long timetableId,
        Boolean isWishedOnly,
        List<String> statuses,
        List<String> courseDirectionTerms,
        Double minCredits,
        List<TargetGrade> targetGrades,
        String disclosure,
        String sortBy,
        String sortOrder,
        Long userId
) {

    public static final String FOUR_OR_MORE_CREDITS = "4+";
    public static final String POPULAR_SORT = "popular";
    public static final String COURSE_DIRECTION_LIMIT_MESSAGE =
            "수업 운영 방식 검색어가 허용 개수 또는 길이를 초과했습니다.";
    private static final String COURSE_DIRECTION_SPLIT_PATTERN = "[,\\n;]+";

    public static final int MAX_STATUS_FILTERS = 20;
    public static final int MAX_STATUS_LENGTH = 50;
    public static final int MAX_COURSE_DIRECTION_LENGTH = 500;
    public static final int MAX_COURSE_DIRECTION_TERMS = 10;
    public static final int MAX_COURSE_DIRECTION_TERM_LENGTH = 100;

    public CourseSearchCriteria {
        statuses = normalizeStatuses(statuses);
        courseDirectionTerms = normalizeDirectionTerms(courseDirectionTerms);
    }

    public static List<String> normalizeCourseDirectionTerms(String rawValue) {
        if (!StringUtils.hasText(rawValue)) {
            return List.of();
        }
        return normalizeDirectionTerms(Arrays.asList(rawValue.split(COURSE_DIRECTION_SPLIT_PATTERN)));
    }

    private static List<String> normalizeStatuses(List<String> values) {
        if (values == null) {
            return List.of();
        }
        List<String> normalized = values.stream()
                .map(CourseSearchCriteria::trimRequired)
                .distinct()
                .toList();
        if (normalized.size() > MAX_STATUS_FILTERS
                || normalized.stream().anyMatch(value -> value.length() > MAX_STATUS_LENGTH)) {
            throw new IllegalArgumentException("강의 상태 필터가 허용 개수 또는 길이를 초과했습니다.");
        }
        return normalized;
    }

    private static List<String> normalizeDirectionTerms(List<String> values) {
        if (values == null) {
            return List.of();
        }
        List<String> normalized = values.stream()
                .map(CourseSearchCriteria::trimRequired)
                .filter(value -> !value.isEmpty())
                .distinct()
                .toList();
        if (normalized.size() > MAX_COURSE_DIRECTION_TERMS
                || normalized.stream().anyMatch(value -> value.length() > MAX_COURSE_DIRECTION_TERM_LENGTH)) {
            throw new IllegalArgumentException(COURSE_DIRECTION_LIMIT_MESSAGE);
        }
        return normalized;
    }

    private static String trimRequired(String value) {
        if (value == null) {
            throw new IllegalArgumentException("검색 조건 값은 null일 수 없습니다.");
        }
        return value.trim();
    }
}
