package bhoon.sugang_helper.academic.course.dto.result;

import bhoon.sugang_helper.academic.course.enums.SemesterType;

public record CourseSearchContext(String year, SemesterType semester) {
}
