package bhoon.sugang_helper.dashboard.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import bhoon.sugang_helper.campus.api.AnnouncementPreview;
import bhoon.sugang_helper.campus.api.ScheduleSummary;
import bhoon.sugang_helper.dashboard.dto.response.DashboardSection;
import bhoon.sugang_helper.dashboard.dto.response.DashboardSnapshotResponse;
import bhoon.sugang_helper.identity.api.users.UserDashboardProfile;
import bhoon.sugang_helper.identity.user.service.UserDashboardQueryService;
import bhoon.sugang_helper.planning.api.PrimaryTimetableSnapshot;
import bhoon.sugang_helper.planning.timetable.service.TimetableService;
import bhoon.sugang_helper.seatalert.api.NotificationChannel;
import bhoon.sugang_helper.seatalert.api.NotificationHistoryItem;
import bhoon.sugang_helper.seatalert.notification.service.NotificationHistoryQueryService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.access.AccessDeniedException;

@ExtendWith(MockitoExtension.class)
class DashboardServiceTest {

    private static final UserDashboardProfile USER = new UserDashboardProfile(
            7L, "user@example.com", "홍길동", "USER", "user@example.com", true, true, true, null, false);

    @Mock
    private UserDashboardQueryService userDashboardQuery;

    @Mock
    private NotificationHistoryQueryService notificationHistoryQuery;

    @Mock
    private TimetableService primaryTimetableQuery;

    @Mock
    private DashboardSectionQueries sectionQueries;

    @InjectMocks
    private DashboardService dashboardService;

    @Test
    @DisplayName("대시보드 스냅샷을 한 번에 조회한다")
    void getDashboardSnapshot() {

        NotificationHistoryItem notification = new NotificationHistoryItem(
                1L, 7L, "TEST-101", "공석 발생", "테스트 메시지", NotificationChannel.WEB,
                LocalDateTime.of(2026, 9, 29, 10, 0));
        ScheduleSummary schedule = new ScheduleSummary(1L, "종강", null, null, null, null, "D-2");
        AnnouncementPreview announcement = new AnnouncementPreview(
                1L, "테스트 공지", "미리보기용 본문", true, LocalDateTime.now());

        when(userDashboardQuery.findCurrentUser()).thenReturn(Optional.of(USER));
        when(notificationHistoryQuery.findLatestForUser(7L)).thenReturn(List.of(notification));
        when(primaryTimetableQuery.findPrimaryForCurrentUser()).thenReturn(Optional.of(
                new PrimaryTimetableSnapshot(10L, "대표 시간표", true, List.of(), List.of(), "0")));
        when(sectionQueries.findUpcomingSchedules()).thenReturn(List.of(schedule));
        when(sectionQueries.findAnnouncements()).thenReturn(List.of(announcement));


        DashboardSnapshotResponse result = dashboardService.getDashboardSnapshot();


        assertThat(result.getUser().name()).isEqualTo("홍길동");
        assertThat(result.getNotifications()).hasSize(1);
        assertThat(result.getNotifications().get(0).courseKey()).isEqualTo("TEST-101");
        assertThat(result.getPrimaryTimetable()).isNotNull();
        assertThat(result.getPrimaryTimetable().name()).isEqualTo("대표 시간표");
        assertThat(result.getUpcomingSchedules()).hasSize(1);
        assertThat(result.getAnnouncements()).hasSize(1);
        assertThat(result.getFailedSections()).isEmpty();
        assertThat(result.getAnnouncements().get(0).title()).isEqualTo("테스트 공지");

        verify(userDashboardQuery).findCurrentUser();
        verify(notificationHistoryQuery).findLatestForUser(7L);
        verify(sectionQueries).findUpcomingSchedules();
        verify(sectionQueries).findAnnouncements();
    }

    @Test
    @DisplayName("비로그인 사용자는 공용 데이터만 조회한다")
    void getDashboardSnapshotForGuest() {

        ScheduleSummary schedule = new ScheduleSummary(1L, "종강", null, null, null, null, "D-2");
        AnnouncementPreview announcement = new AnnouncementPreview(
                1L, "테스트 공지", "미리보기용 본문", true, LocalDateTime.now());

        when(userDashboardQuery.findCurrentUser()).thenReturn(Optional.empty());
        when(sectionQueries.findUpcomingSchedules()).thenReturn(List.of(schedule));
        when(sectionQueries.findAnnouncements()).thenReturn(List.of(announcement));


        DashboardSnapshotResponse result = dashboardService.getDashboardSnapshot();


        assertThat(result.getUser()).isNull();
        assertThat(result.getNotifications()).isEmpty();
        assertThat(result.getPrimaryTimetable()).isNull();
        assertThat(result.getUpcomingSchedules()).hasSize(1);
        assertThat(result.getAnnouncements()).hasSize(1);

        verify(userDashboardQuery).findCurrentUser();
        verifyNoInteractions(notificationHistoryQuery, primaryTimetableQuery);
        verify(sectionQueries).findUpcomingSchedules();
        verify(sectionQueries).findAnnouncements();
    }

    @Test
    @DisplayName("시간표 권한 오류는 공지 조회 실패와 함께 발생해도 전파한다")
    void propagatesTimetableAccessFailure() {
        AccessDeniedException accessDenied = new AccessDeniedException("시간표 접근 거부");
        when(userDashboardQuery.findCurrentUser()).thenReturn(Optional.of(USER));
        when(sectionQueries.findAnnouncements()).thenThrow(new DataAccessResourceFailureException("공지 조회 실패"));
        when(primaryTimetableQuery.findPrimaryForCurrentUser()).thenThrow(accessDenied);

        assertThatThrownBy(dashboardService::getDashboardSnapshot).isSameAs(accessDenied);
    }

    @Test
    @DisplayName("사용자 확인 오류를 게스트 응답으로 바꾸지 않는다")
    void propagatesUserLookupFailure() {
        DataAccessResourceFailureException failure = new DataAccessResourceFailureException("사용자 조회 실패");
        when(userDashboardQuery.findCurrentUser()).thenThrow(failure);

        assertThatThrownBy(dashboardService::getDashboardSnapshot).isSameAs(failure);
        verifyNoInteractions(sectionQueries, notificationHistoryQuery, primaryTimetableQuery);
    }

    @Test
    @DisplayName("게스트의 모든 공용 영역이 실패하면 조회 오류를 전파한다")
    void propagatesFailureWhenNoGuestSectionIsAvailable() {
        DataAccessResourceFailureException failure = new DataAccessResourceFailureException("공용 조회 실패");
        when(userDashboardQuery.findCurrentUser()).thenReturn(Optional.empty());
        when(sectionQueries.findUpcomingSchedules()).thenThrow(failure);
        when(sectionQueries.findAnnouncements()).thenThrow(failure);

        assertThatThrownBy(dashboardService::getDashboardSnapshot).isSameAs(failure);
        verifyNoInteractions(notificationHistoryQuery, primaryTimetableQuery);
    }

    @Test
    @DisplayName("게스트의 일정 조회 실패와 정상적인 빈 공지 목록을 구분한다")
    void returnsPartialGuestSnapshot() {
        when(userDashboardQuery.findCurrentUser()).thenReturn(Optional.empty());
        when(sectionQueries.findUpcomingSchedules()).thenThrow(new DataAccessResourceFailureException("일정 조회 실패"));
        when(sectionQueries.findAnnouncements()).thenReturn(List.of());

        DashboardSnapshotResponse result = dashboardService.getDashboardSnapshot();

        assertThat(result.getAnnouncements()).isEmpty();
        assertThat(result.getFailedSections()).containsExactly(DashboardSection.UPCOMING_SCHEDULES);
        assertThat(result.getUser()).isNull();
        assertThat(result.getPrimaryTimetable()).isNull();
        verifyNoInteractions(notificationHistoryQuery, primaryTimetableQuery);
    }
}
