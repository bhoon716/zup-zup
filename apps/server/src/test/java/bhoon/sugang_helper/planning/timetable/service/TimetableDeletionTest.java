package bhoon.sugang_helper.planning.timetable.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import bhoon.sugang_helper.academic.api.catalog.CourseCatalog;
import bhoon.sugang_helper.identity.api.users.CurrentUserQuery;
import bhoon.sugang_helper.identity.api.users.UserIdentity;
import bhoon.sugang_helper.planning.timetable.entity.CustomSchedule;
import bhoon.sugang_helper.planning.timetable.entity.CustomScheduleTime;
import bhoon.sugang_helper.planning.timetable.entity.Timetable;
import bhoon.sugang_helper.planning.timetable.entity.TimetableEntry;
import java.time.LocalTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@DataJpaTest
@Import(TimetableService.class)
class TimetableDeletionTest {

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private TimetableService timetableService;

    @MockitoBean
    private CurrentUserQuery currentUserQuery;

    @MockitoBean
    private CourseCatalog courseCatalog;

    @Test
    @DisplayName("시간표에서 강좌와 일정을 삭제하면 일정 시간까지 삭제되고 다른 강좌는 남는다")
    void removesOnlySelectedEntriesAndScheduleTimes() {
        given(currentUserQuery.requireCurrentUser()).willReturn(new UserIdentity(1L, false));
        Timetable timetable = Timetable.builder().userId(1L).name("시간표").build();
        TimetableEntry entry = TimetableEntry.builder().courseKey("CK1").build();
        timetable.addEntry(entry);
        timetable.addEntry(TimetableEntry.builder().courseKey("CK2").build());
        CustomSchedule schedule = CustomSchedule.builder().title("회의").build();
        CustomScheduleTime time = CustomScheduleTime.builder().dayOfWeek("MONDAY")
                .startTime(LocalTime.of(9, 0)).endTime(LocalTime.of(10, 0)).build();
        schedule.addTime(time);
        timetable.addCustomSchedule(schedule);
        entityManager.persistAndFlush(timetable);
        entityManager.clear();

        timetableService.deleteCourse(timetable.getId(), entry.getCourseKey());
        timetableService.deleteCustomSchedule(timetable.getId(), schedule.getId());
        entityManager.flush();
        entityManager.clear();

        assertThat(entityManager.find(TimetableEntry.class, entry.getId())).isNull();
        assertThat(entityManager.find(CustomSchedule.class, schedule.getId())).isNull();
        assertThat(entityManager.find(CustomScheduleTime.class, time.getId())).isNull();
        assertThat(entityManager.find(Timetable.class, timetable.getId()).getEntries())
                .extracting(TimetableEntry::getCourseKey).containsExactly("CK2");
    }
}
