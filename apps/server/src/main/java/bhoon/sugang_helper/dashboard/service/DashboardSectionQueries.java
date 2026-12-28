package bhoon.sugang_helper.dashboard.service;

import bhoon.sugang_helper.campus.api.AcademicSchedules;
import bhoon.sugang_helper.campus.api.AnnouncementPreview;
import bhoon.sugang_helper.campus.api.Announcements;
import bhoon.sugang_helper.campus.api.ScheduleSummary;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
public class DashboardSectionQueries {

    private static final int DASHBOARD_ANNOUNCEMENT_LIMIT = 4;

    private final AcademicSchedules academicSchedules;
    private final Announcements announcements;

    public List<ScheduleSummary> findUpcomingSchedules() {
        return academicSchedules.findUpcomingSchedules();
    }

    public List<AnnouncementPreview> findAnnouncements() {
        return announcements.findDashboardAnnouncements(DASHBOARD_ANNOUNCEMENT_LIMIT);
    }
}
