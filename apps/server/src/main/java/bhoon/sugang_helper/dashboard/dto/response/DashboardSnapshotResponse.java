package bhoon.sugang_helper.dashboard.dto.response;

import bhoon.sugang_helper.campus.api.AnnouncementPreview;
import bhoon.sugang_helper.campus.api.ScheduleSummary;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class DashboardSnapshotResponse {

    private final DashboardUserResult user;

    private final List<DashboardNotificationResult> notifications;

    private final DashboardPrimaryTimetableResult primaryTimetable;

    private final List<ScheduleSummary> upcomingSchedules;

    private final List<AnnouncementPreview> announcements;

    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private final List<DashboardSection> failedSections;

    public static DashboardSnapshotResponse forGuest(List<ScheduleSummary> upcomingSchedules,
                                                     List<AnnouncementPreview> announcements,
                                                     List<DashboardSection> failedSections) {
        return new DashboardSnapshotResponse(null, List.of(), null, upcomingSchedules, announcements, failedSections);
    }

    public static DashboardSnapshotResponse forSignedInUser(DashboardUserResult user,
                                                            List<DashboardNotificationResult> notifications,
                                                            DashboardPrimaryTimetableResult primaryTimetable,
                                                            List<ScheduleSummary> upcomingSchedules,
                                                            List<AnnouncementPreview> announcements,
                                                            List<DashboardSection> failedSections) {
        return new DashboardSnapshotResponse(
                user, notifications, primaryTimetable, upcomingSchedules, announcements, failedSections);
    }
}
