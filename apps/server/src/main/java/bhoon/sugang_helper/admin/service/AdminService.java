package bhoon.sugang_helper.admin.service;

import bhoon.sugang_helper.academic.api.operations.CrawlerAdminSnapshot;
import bhoon.sugang_helper.academic.api.operations.CrawlerRuns;
import bhoon.sugang_helper.academic.api.operations.CrawlerTargets;
import bhoon.sugang_helper.admin.dto.response.AdminDashboardSnapshotResponse;
import bhoon.sugang_helper.admin.dto.response.AdminOverviewResponse;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.common.api.security.SecurityUtil;
import bhoon.sugang_helper.identity.api.notifications.NotificationRecipient;
import bhoon.sugang_helper.identity.api.notifications.NotificationRecipients;
import bhoon.sugang_helper.identity.api.users.UserStatistics;
import bhoon.sugang_helper.seatalert.api.NotificationOperations;
import bhoon.sugang_helper.seatalert.api.Subscriptions;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminService {

    private static final long CRAWLER_DELAY_MINUTES = 15L;
    private final UserStatistics userStatistics;
    private final NotificationRecipients userNotificationQuery;
    private final Subscriptions subscriptionQueryService;
    private final NotificationOperations notificationTestSender;
    private final CrawlerTargets crawlerAdminSnapshotQuery;
    private final CrawlerRuns crawlerStatusQuery;

    private AdminOverviewResponse getDashboardOverview(CrawlerAdminSnapshot crawlTarget) {
        LocalDateTime now = LocalDateTime.now();
        long totalUsers = userStatistics.countUsers();
        long totalActiveSubscriptions = subscriptionQueryService.countActiveSubscriptions(
                crawlTarget.year(), crawlTarget.semester());
        LocalDateTime lastCrawledAt = crawlerStatusQuery.findLastSuccessAt().orElse(null);

        return AdminOverviewResponse.of(
                totalUsers,
                totalActiveSubscriptions,
                resolveCrawlerStatus(now, lastCrawledAt),
                lastCrawledAt,
                now);
    }

    @Transactional(readOnly = true)
    public AdminDashboardSnapshotResponse getDashboardSnapshot() {
        CrawlerAdminSnapshot crawlTarget = crawlerAdminSnapshotQuery.findCurrentAdminSnapshot();
        AdminOverviewResponse overview = getDashboardOverview(crawlTarget);

        return AdminDashboardSnapshotResponse.of(overview, crawlTarget);
    }

    private String resolveCrawlerStatus(LocalDateTime now, LocalDateTime lastCrawledAt) {
        if (lastCrawledAt == null) {
            return "UNKNOWN";
        }
        if (now.minusMinutes(CRAWLER_DELAY_MINUTES).isAfter(lastCrawledAt)) {
            return "DEGRADED";
        }
        return "RUNNING";
    }

    public void sendTestNotification() {
        NotificationRecipient user = userNotificationQuery.findByEmail(SecurityUtil.getCurrentUserEmail())
                .filter(recipient -> !recipient.deleted())
                .orElseThrow(() -> new CustomException(ErrorCode.USER_NOT_FOUND));
        notificationTestSender.sendAdminTestNotification(user);
    }
}
