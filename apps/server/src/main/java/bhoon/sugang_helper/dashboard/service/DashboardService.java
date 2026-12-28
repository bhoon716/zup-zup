package bhoon.sugang_helper.dashboard.service;

import bhoon.sugang_helper.campus.api.AnnouncementPreview;
import bhoon.sugang_helper.campus.api.ScheduleSummary;
import bhoon.sugang_helper.dashboard.dto.response.DashboardNotificationResult;
import bhoon.sugang_helper.dashboard.dto.response.DashboardPrimaryTimetableResult;
import bhoon.sugang_helper.dashboard.dto.response.DashboardSection;
import bhoon.sugang_helper.dashboard.dto.response.DashboardSnapshotResponse;
import bhoon.sugang_helper.dashboard.dto.response.DashboardUserResult;
import bhoon.sugang_helper.identity.api.users.UserDashboardProfile;
import bhoon.sugang_helper.identity.api.users.UserDashboardProfiles;
import bhoon.sugang_helper.planning.api.Timetables;
import bhoon.sugang_helper.seatalert.api.NotificationHistoryQueries;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class DashboardService {

    private final UserDashboardProfiles userDashboardQuery;
    private final NotificationHistoryQueries notificationHistoryQuery;
    private final Timetables primaryTimetableQuery;
    private final DashboardSectionQueries sectionQueries;

    public DashboardSnapshotResponse getDashboardSnapshot() {
        Optional<UserDashboardProfile> currentUser = userDashboardQuery.findCurrentUser();
        Map<DashboardSection, DataAccessException> failures = new EnumMap<>(DashboardSection.class);
        List<ScheduleSummary> upcomingSchedules = readSection(
                DashboardSection.UPCOMING_SCHEDULES, sectionQueries::findUpcomingSchedules, failures);
        List<AnnouncementPreview> announcements = readSection(
                DashboardSection.ANNOUNCEMENTS, sectionQueries::findAnnouncements, failures);
        List<DashboardSection> failedSections = List.copyOf(failures.keySet());

        if (currentUser.isEmpty()) {
            if (failures.size() == DashboardSection.values().length) {
                throw failures.get(DashboardSection.UPCOMING_SCHEDULES);
            }
            return DashboardSnapshotResponse.forGuest(upcomingSchedules, announcements, failedSections);
        }

        return signedInSnapshot(currentUser.orElseThrow(), upcomingSchedules, announcements, failedSections);
    }

    private DashboardSnapshotResponse signedInSnapshot(UserDashboardProfile user, List<ScheduleSummary> schedules,
                                                        List<AnnouncementPreview> announcements,
                                                        List<DashboardSection> failedSections) {
        DashboardUserResult userResponse = DashboardUserResult.from(user);

        List<DashboardNotificationResult> notifications = notificationHistoryQuery
                .findLatestForUser(user.id())
                .stream()
                .map(DashboardNotificationResult::from)
                .toList();

        DashboardPrimaryTimetableResult primaryTimetable = primaryTimetableQuery.findPrimaryForCurrentUser()
                .map(DashboardPrimaryTimetableResult::from)
                .orElse(null);

        return DashboardSnapshotResponse.forSignedInUser(
                userResponse, notifications, primaryTimetable, schedules, announcements, failedSections);
    }

    private <T> List<T> readSection(DashboardSection section, Supplier<List<T>> query,
                                    Map<DashboardSection, DataAccessException> failures) {
        try {
            return query.get();
        } catch (DataAccessException exception) {
            log.warn("대시보드 영역 조회 실패: {}", section, exception);
            failures.put(section, exception);
            return List.of();
        }
    }
}
