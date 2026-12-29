package bhoon.sugang_helper.academic.course.dto.request;

import bhoon.sugang_helper.academic.course.dto.criteria.CourseSearchCriteria;
import bhoon.sugang_helper.academic.course.dto.criteria.CourseSelectedSchedule;
import bhoon.sugang_helper.academic.course.enums.CourseClassification;
import bhoon.sugang_helper.academic.course.enums.CourseDayOfWeek;
import bhoon.sugang_helper.academic.course.enums.CourseStatus;
import bhoon.sugang_helper.academic.course.enums.DisclosureStatus;
import bhoon.sugang_helper.academic.course.enums.GradingMethod;
import bhoon.sugang_helper.academic.course.enums.LectureLanguage;
import bhoon.sugang_helper.academic.course.enums.TargetGrade;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.util.StringUtils;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class CourseSearchCondition {

    private static final String CREDITS_FIELD = "credits";
    private static final String SELECTED_SCHEDULES_FIELD = "selectedSchedules";
    private static final int MAX_SELECTED_SCHEDULES = 84;
    private static final String DEFAULT_SORT_ORDER = "desc";

    private static final String DEFAULT_SORT_BY = CourseSearchCriteria.POPULAR_SORT;
    private static final Set<String> WISHLIST_SORT_ALIASES = Set.of(
            "wishlist", "wishlistcount", "wishlist_count", "wished");

    @Size(max = 100)
    private String name;

    @Size(max = 100)
    private String keyword;

    @Size(max = 100)
    private String professor;

    @Size(max = 30)
    private String subjectCode;

    @Size(max = 4)
    private String academicYear;

    @Size(max = 30)
    private String semester;

    @Size(max = 20)
    private List<@Size(max = 50) String> classifications;

    @Size(max = 100)
    private String department;

    @Size(max = 20)
    private List<@Size(max = 50) String> gradingMethods;

    @Size(max = 20)
    private List<@Size(max = 50) String> lectureLanguages;

    private Boolean isAvailableOnly;

    @Size(max = 10)
    private String dayOfWeek;

    @Size(max = MAX_SELECTED_SCHEDULES)
    private List<@Valid ScheduleCondition> selectedSchedules;

    @Size(max = 20)
    private List<@Size(max = 10) String> credits;

    @Min(0)
    @Max(24)
    private Integer lectureHours;

    @Min(0)
    @Max(24)
    private Integer minLectureHours;

    @Size(max = 100)
    private String generalCategory;

    @Size(max = 100)
    private String generalDetail;

    private Long timetableId;

    private Boolean isWishedOnly;

    @Size(max = CourseSearchCriteria.MAX_STATUS_FILTERS)
    private List<@Size(max = CourseSearchCriteria.MAX_STATUS_LENGTH) String> statuses;

    @Size(max = CourseSearchCriteria.MAX_COURSE_DIRECTION_LENGTH)
    private String courseDirection;

    @DecimalMin("0.0")
    @DecimalMax("30.0")
    private Double minCredits;

    @Size(max = 10)
    private List<@NotNull TargetGrade> targetGrades;

    @Size(max = 20)
    private String disclosure;

    private String sortBy;

    @Pattern(regexp = "asc|desc")
    private String sortOrder;

    public CourseSearchCriteria toCriteria(Long userId) {
        validateSearchValues();
        return CourseSearchCriteria.builder()
                .name(name)
                .keyword(keyword)
                .professor(professor)
                .subjectCode(subjectCode)
                .academicYear(academicYear)
                .semester(semester)
                .classifications(classifications)
                .department(department)
                .gradingMethods(gradingMethods)
                .lectureLanguages(lectureLanguages)
                .isAvailableOnly(isAvailableOnly)
                .dayOfWeek(dayOfWeek)
                .selectedSchedules(toSelectedSchedules())
                .credits(credits)
                .lectureHours(lectureHours)
                .minLectureHours(minLectureHours)
                .generalCategory(generalCategory)
                .generalDetail(generalDetail)
                .timetableId(timetableId)
                .isWishedOnly(isWishedOnly)
                .statuses(statuses)
                .courseDirectionTerms(courseDirectionTerms())
                .minCredits(minCredits)
                .targetGrades(targetGrades)
                .disclosure(disclosure)
                .sortBy(getSortBy())
                .sortOrder(Objects.requireNonNullElse(sortOrder, DEFAULT_SORT_ORDER))
                .userId(userId)
                .build();
    }

    private List<CourseSelectedSchedule> toSelectedSchedules() {
        if (selectedSchedules == null) {
            return List.of();
        }
        return selectedSchedules.stream()
                .map(this::toSelectedSchedule)
                .toList();
    }

    private CourseSelectedSchedule toSelectedSchedule(ScheduleCondition schedule) {
        if (schedule == null || schedule.getStartTime() == null || schedule.getEndTime() == null) {
            throw invalidInput(SELECTED_SCHEDULES_FIELD);
        }
        try {
            return new CourseSelectedSchedule(schedule.getDayOfWeek(),
                    LocalTime.parse(schedule.getStartTime()), LocalTime.parse(schedule.getEndTime()));
        } catch (DateTimeParseException | IllegalArgumentException exception) {
            throw invalidInput(SELECTED_SCHEDULES_FIELD);
        }
    }

    private List<String> courseDirectionTerms() {
        try {
            return CourseSearchCriteria.normalizeCourseDirectionTerms(courseDirection);
        } catch (IllegalArgumentException exception) {
            throw invalidInput("courseDirection");
        }
    }

    @Pattern(regexp = "name|popular|rating|current|available")
    public String getSortBy() {
        return normalizeSortBy(sortBy);
    }

    private void validateSearchValues() {
        if (StringUtils.hasText(keyword) && StringUtils.hasText(name)) {
            throw invalidInput("keyword/name");
        }
        validateEnumValues(classifications, CourseClassification::from, "classifications");
        validateEnumValues(gradingMethods, GradingMethod::from, "gradingMethods");
        validateEnumValues(lectureLanguages, LectureLanguage::from, "lectureLanguages");
        validateEnumValues(statuses, CourseStatus::from, "statuses");
        if (StringUtils.hasText(dayOfWeek) && CourseDayOfWeek.from(dayOfWeek) == null) {
            throw invalidInput("dayOfWeek");
        }
        if (StringUtils.hasText(disclosure) && DisclosureStatus.from(disclosure) == null) {
            throw invalidInput("disclosure");
        }
        validateCredits();
        if (minLectureHours != null && lectureHours != null && minLectureHours > lectureHours) {
            throw invalidInput("lectureHours");
        }
    }

    private void validateCredits() {
        if (credits == null) {
            return;
        }
        for (String credit : credits) {
            if (CourseSearchCriteria.FOUR_OR_MORE_CREDITS.equals(credit)) {
                continue;
            }
            if (credit == null) {
                throw invalidInput(CREDITS_FIELD);
            }
            try {
                double value = Double.parseDouble(credit);
                if (!Double.isFinite(value) || value < 0 || value > 30) {
                    throw invalidInput(CREDITS_FIELD);
                }
            } catch (NumberFormatException ex) {
                throw invalidInput(CREDITS_FIELD);
            }
        }
    }

    @AssertTrue(message = CourseSearchCriteria.COURSE_DIRECTION_LIMIT_MESSAGE)
    @JsonIgnore
    public boolean isCourseDirectionComplexityValid() {
        try {
            CourseSearchCriteria.normalizeCourseDirectionTerms(courseDirection);
            return true;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private <T> void validateEnumValues(List<String> values, Function<String, T> mapper,
                                        String field) {
        if (values == null) {
            return;
        }
        for (String value : values) {
            if (value == null || mapper.apply(value) == null) {
                throw invalidInput(field);
            }
        }
    }

    private CustomException invalidInput(String field) {
        return new CustomException(ErrorCode.INVALID_INPUT, "검색 조건이 올바르지 않습니다: " + field);
    }

    private String normalizeSortBy(String value) {
        if (value == null) {
            return DEFAULT_SORT_BY;
        }
        String normalized = value.trim();
        return WISHLIST_SORT_ALIASES.contains(normalized.toLowerCase(Locale.ROOT))
                ? DEFAULT_SORT_BY
                : normalized;
    }
}
