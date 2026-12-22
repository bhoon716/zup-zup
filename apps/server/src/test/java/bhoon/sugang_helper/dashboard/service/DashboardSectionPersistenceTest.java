package bhoon.sugang_helper.dashboard.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import bhoon.sugang_helper.campus.announcement.entity.Announcement;
import bhoon.sugang_helper.campus.announcement.repository.AnnouncementRepository;
import bhoon.sugang_helper.campus.announcement.service.AnnouncementService;
import bhoon.sugang_helper.campus.schedule.entity.Schedule;
import bhoon.sugang_helper.campus.schedule.repository.ScheduleRepository;
import bhoon.sugang_helper.campus.schedule.service.ScheduleService;
import bhoon.sugang_helper.dashboard.dto.response.DashboardSection;
import bhoon.sugang_helper.dashboard.dto.response.DashboardSnapshotResponse;
import bhoon.sugang_helper.identity.api.users.UserDashboardProfile;
import bhoon.sugang_helper.identity.api.users.UserDashboardProfiles;
import bhoon.sugang_helper.planning.api.PrimaryTimetableSnapshot;
import bhoon.sugang_helper.planning.api.Timetables;
import bhoon.sugang_helper.seatalert.api.NotificationHistoryQueries;
import bhoon.sugang_helper.seatalert.api.NotificationPublications;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@DataJpaTest
@Import({DashboardService.class, DashboardSectionQueries.class, AnnouncementService.class,
        ScheduleService.class, SimpleMeterRegistry.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DashboardSectionPersistenceTest {

    @Autowired
    private DashboardService dashboard;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ScheduleRepository schedules;

    @Autowired
    private AnnouncementRepository announcements;

    @MockitoBean
    private UserDashboardProfiles userDashboardQuery;

    @MockitoBean
    private Timetables timetables;

    @MockitoBean
    private NotificationHistoryQueries notificationHistoryQueries;

    @MockitoBean
    private NotificationPublications notificationPublications;

    @Test
    @DisplayName("공지 SQL 오류가 발생해도 일정과 대표 시간표를 반환한다")
    void announcementSqlFailureKeepsOtherSections() {
        LocalDate tomorrow = LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(1);
        schedules.save(Schedule.builder().scheduleType("수강 신청").startDate(tomorrow).endDate(tomorrow).build());
        when(userDashboardQuery.findCurrentUser()).thenReturn(Optional.of(new UserDashboardProfile(
                7L, "user@example.com", "홍길동", "USER", "user@example.com",
                true, true, true, null, false)));
        when(timetables.findPrimaryForCurrentUser()).thenReturn(Optional.of(
                new PrimaryTimetableSnapshot(10L, "대표 시간표", true, List.of(), List.of(), "0")));

        jdbc.execute("ALTER TABLE announcements RENAME TO unavailable_announcements");
        try {
            DashboardSnapshotResponse result = dashboard.getDashboardSnapshot();

            assertThat(result.getAnnouncements()).isEmpty();
            assertThat(result.getFailedSections()).containsExactly(DashboardSection.ANNOUNCEMENTS);
            assertThat(result.getUpcomingSchedules()).singleElement()
                    .satisfies(schedule -> assertThat(schedule.scheduleType()).isEqualTo("수강 신청"));
            assertThat(result.getPrimaryTimetable().name()).isEqualTo("대표 시간표");
        } finally {
            jdbc.execute("ALTER TABLE unavailable_announcements RENAME TO announcements");
        }
    }

    @Test
    @DisplayName("일정 SQL 오류 뒤에도 실제 공지 조회 트랜잭션이 성공한다")
    void scheduleSqlFailureAllowsSubsequentAnnouncementQuery() {
        announcements.save(Announcement.builder().title("수강 신청 안내").content("공지 본문").published(true).build());
        when(userDashboardQuery.findCurrentUser()).thenReturn(Optional.empty());

        jdbc.execute("ALTER TABLE schedules RENAME TO unavailable_schedules");
        try {
            DashboardSnapshotResponse result = dashboard.getDashboardSnapshot();

            assertThat(result.getUpcomingSchedules()).isEmpty();
            assertThat(result.getAnnouncements()).singleElement()
                    .satisfies(announcement -> assertThat(announcement.title()).isEqualTo("수강 신청 안내"));
            assertThat(result.getFailedSections()).containsExactly(DashboardSection.UPCOMING_SCHEDULES);
        } finally {
            jdbc.execute("ALTER TABLE unavailable_schedules RENAME TO schedules");
        }
    }
}
