package bhoon.sugang_helper.seatalert.subscription.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import bhoon.sugang_helper.academic.course.entity.Course;
import bhoon.sugang_helper.academic.course.repository.CourseRepository;
import bhoon.sugang_helper.academic.course.service.CourseCatalogQueryService;
import bhoon.sugang_helper.academic.crawling.service.CourseCrawlerTargetService;
import bhoon.sugang_helper.common.api.security.SecurityUtil;
import bhoon.sugang_helper.identity.user.entity.User;
import bhoon.sugang_helper.identity.user.enums.Role;
import bhoon.sugang_helper.identity.user.repository.UserRepository;
import bhoon.sugang_helper.identity.user.service.UserIdentityQueryService;
import bhoon.sugang_helper.identity.api.notifications.NotificationRecipients;
import bhoon.sugang_helper.seatalert.notification.service.SeatNotificationDeliveryStateService;
import bhoon.sugang_helper.seatalert.subscription.entity.Subscription;
import bhoon.sugang_helper.seatalert.subscription.repository.SubscriptionEndRepository;
import bhoon.sugang_helper.seatalert.subscription.repository.SubscriptionRepository;
import jakarta.persistence.EntityManager;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.util.ReflectionTestUtils;

@DataJpaTest
class SubscriptionServiceQueryCountTest {

    @Autowired
    private SubscriptionRepository subscriptionRepository;

    @Autowired
    private SubscriptionEndRepository subscriptionEndRepository;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    private SessionFactory sessionFactory;

    @BeforeEach
    void setUp() {
        sessionFactory = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class);
        sessionFactory.getStatistics().setStatisticsEnabled(true);
        sessionFactory.getStatistics().clear();
    }

    @Test
    @DisplayName("내 구독 조회의 쿼리 수는 구독 개수와 무관하게 일정하다")
    void mySubscriptionsUsesAConstantNumberOfQueriesRegardlessOfSubscriptionCount() {

        User user = userRepository.save(User.builder()
                .name("Tester")
                .email("test@example.com")
                .role(Role.USER)
                .build());
        Course first = courseRepository.save(course("course-1", "First"));
        Course second = courseRepository.save(course("course-2", "Second"));
        subscriptionRepository.save(Subscription.builder().userId(user.getId()).courseKey(first.getCourseKey())
                .isActive(true).build());
        subscriptionRepository.save(Subscription.builder().userId(user.getId()).courseKey(second.getCourseKey())
                .isActive(true).build());
        entityManager.flush();
        entityManager.clear();
        sessionFactory.getStatistics().clear();

        SubscriptionService service = new SubscriptionService(subscriptionRepository,
                new CourseCatalogQueryService(courseRepository),
                new UserIdentityQueryService(userRepository),
                mock(CourseCrawlerTargetService.class),
                subscriptionEndRepository,
                mock(NotificationRecipients.class),
                mock(SeatNotificationDeliveryStateService.class));
        ReflectionTestUtils.setField(service, "maxLimit", 3);


        try (var securityUtil = mockStatic(SecurityUtil.class)) {
            securityUtil.when(SecurityUtil::getCurrentUserEmail).thenReturn("test@example.com");

            assertThat(service.getMySubscriptions()).hasSize(2);
        }

        assertThat(sessionFactory.getStatistics().getPrepareStatementCount()).isEqualTo(3);
    }

    private Course course(String courseKey, String name) {
        return Course.builder()
                .courseKey(courseKey)
                .subjectCode(courseKey)
                .name(name)
                .classNumber("1")
                .professor("Professor")
                .capacity(30)
                .current(0)
                .academicYear("2026")
                .semester("U211600010")
                .build();
    }
}
