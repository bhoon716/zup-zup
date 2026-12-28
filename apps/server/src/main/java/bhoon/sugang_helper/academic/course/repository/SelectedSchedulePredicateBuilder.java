package bhoon.sugang_helper.academic.course.repository;

import static bhoon.sugang_helper.academic.course.entity.QCourse.course;

import bhoon.sugang_helper.academic.course.dto.criteria.CourseSelectedSchedule;
import bhoon.sugang_helper.academic.course.entity.QCourseSchedule;
import com.querydsl.core.BooleanBuilder;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.JPAExpressions;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class SelectedSchedulePredicateBuilder {

    BooleanExpression build(List<CourseSelectedSchedule> selectedSchedules) {
        if (selectedSchedules == null || selectedSchedules.isEmpty()) {
            return null;
        }

        QCourseSchedule schedule = QCourseSchedule.courseSchedule;
        BooleanBuilder selectedSlots = buildSelectedSlots(schedule, mergeContiguousConditions(selectedSchedules));

        return course.schedules.isNotEmpty()
                .and(JPAExpressions.selectOne()
                        .from(schedule)
                        .where(schedule.course.eq(course)
                                .and(selectedSlots.not()))
                        .notExists());
    }

    private List<CourseSelectedSchedule> mergeContiguousConditions(List<CourseSelectedSchedule> conditions) {
        if (conditions.size() <= 1) {
            return conditions;
        }

        List<CourseSelectedSchedule> sorted = conditions.stream()
                .sorted(Comparator.comparing(CourseSelectedSchedule::dayOfWeek)
                        .thenComparing(CourseSelectedSchedule::startTime))
                .toList();
        List<CourseSelectedSchedule> merged = new ArrayList<>();
        CourseSelectedSchedule current = sorted.getFirst();
        for (int i = 1; i < sorted.size(); i++) {
            CourseSelectedSchedule next = sorted.get(i);
            if (current.dayOfWeek() != next.dayOfWeek() || next.startTime().isAfter(current.endTime())) {
                merged.add(current);
                current = next;
            } else if (next.endTime().isAfter(current.endTime())) {
                current = new CourseSelectedSchedule(current.dayOfWeek(), current.startTime(), next.endTime());
            }
        }
        merged.add(current);
        return merged;
    }

    private BooleanBuilder buildSelectedSlots(
            QCourseSchedule schedule, List<CourseSelectedSchedule> conditions) {
        BooleanBuilder selectedSlots = new BooleanBuilder();
        for (CourseSelectedSchedule condition : conditions) {
            selectedSlots.or(schedule.dayOfWeek.eq(condition.dayOfWeek())
                    .and(schedule.startTime.goe(condition.startTime()))
                    .and(schedule.endTime.loe(condition.endTime())));
        }
        return selectedSlots;
    }
}
