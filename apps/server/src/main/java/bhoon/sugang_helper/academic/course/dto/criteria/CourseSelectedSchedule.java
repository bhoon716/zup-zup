package bhoon.sugang_helper.academic.course.dto.criteria;

import bhoon.sugang_helper.academic.course.enums.CourseDayOfWeek;
import java.time.LocalTime;

public record CourseSelectedSchedule(CourseDayOfWeek dayOfWeek, LocalTime startTime, LocalTime endTime) {

    public CourseSelectedSchedule {
        if (dayOfWeek == null || startTime == null || endTime == null || !startTime.isBefore(endTime)) {
            throw new IllegalArgumentException("요일 또는 수업 시간 범위가 올바르지 않습니다.");
        }
    }
}
