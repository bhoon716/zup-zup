package bhoon.sugang_helper.planning.wishlist.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import bhoon.sugang_helper.academic.course.entity.Course;
import bhoon.sugang_helper.academic.course.repository.CourseRepository;
import bhoon.sugang_helper.academic.course.service.CourseCatalogQueryService;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.common.config.TestContainerFixtures;
import bhoon.sugang_helper.identity.user.entity.User;
import bhoon.sugang_helper.identity.user.enums.Role;
import bhoon.sugang_helper.identity.user.repository.UserRepository;
import bhoon.sugang_helper.identity.user.service.UserIdentityQueryService;
import bhoon.sugang_helper.planning.wishlist.entity.Wishlist;
import bhoon.sugang_helper.planning.wishlist.repository.WishlistRepository;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Tag("migration")
@Testcontainers
@DataJpaTest(showSql = false, properties = {
    "spring.autoconfigure.exclude=",
    "spring.flyway.enabled=true",
    "spring.jpa.hibernate.ddl-auto=validate"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({WishlistService.class, UserIdentityQueryService.class, CourseCatalogQueryService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class WishlistExplicitStateMySqlTest {

    private static final String OWNER = "wishlist-owner@example.invalid";
    private static final String COURSE_KEY = "2026:2:ABC:01";
    private static final String EQUIVALENT_KEY = "2026:2:abc:01";

    @Container
    static final MySQLContainer<?> MYSQL = TestContainerFixtures.mysql();

    @Autowired private WishlistService wishlistService;

    @Autowired private WishlistRepository wishlists;

    @Autowired private UserRepository users;

    @BeforeAll
    static void createCourse(@Autowired CourseRepository courses) {
        courses.save(Course.builder()
                .courseKey(COURSE_KEY).subjectCode("ABC").name("자료구조").classNumber("01")
                .academicYear("2026").semester("2").capacity(20).current(10)
                .build());
    }

    @DynamicPropertySource
    static void dataSource(DynamicPropertyRegistry properties) {
        TestContainerFixtures.registerMySql(properties, MYSQL);
    }

    @DisplayName("동시 요청과 반복 요청 후에도 지정한 찜 상태를 유지한다")
    @Test
    @WithMockUser(username = OWNER)
    void concurrentAndRepeatedWritesPreserveDesiredState() throws Exception {
        long ownerId = createUser(OWNER);
        long otherId = createUser("wishlist-other@example.invalid");
        wishlists.save(Wishlist.builder().userId(otherId).courseKey(COURSE_KEY).build());

        runConcurrently(
                () -> wishlistService.addWishlist(COURSE_KEY),
                () -> wishlistService.addWishlist(EQUIVALENT_KEY)
        );

        assertThat(wishlists.findByUserId(ownerId)).hasSize(1);
        Wishlist inserted = wishlists.findByUserIdAndCourseKey(ownerId, COURSE_KEY).orElseThrow();
        assertThat(inserted.getCreatedAt()).isNotNull().isEqualTo(inserted.getUpdatedAt());

        wishlistService.addWishlist(EQUIVALENT_KEY);

        Wishlist repeated = wishlists.findByUserIdAndCourseKey(ownerId, COURSE_KEY).orElseThrow();
        assertThat(repeated.getId()).isEqualTo(inserted.getId());
        assertThat(repeated.getCourseKey()).isEqualTo(COURSE_KEY);
        assertThat(repeated.getCreatedAt()).isEqualTo(inserted.getCreatedAt());
        assertThat(repeated.getUpdatedAt()).isEqualTo(inserted.getUpdatedAt());

        runConcurrently(
                () -> wishlistService.removeWishlist(COURSE_KEY),
                () -> wishlistService.removeWishlist(EQUIVALENT_KEY)
        );
        wishlistService.removeWishlist(COURSE_KEY);

        assertThat(wishlists.findByUserId(ownerId)).isEmpty();
        assertThat(wishlists.findByUserIdAndCourseKey(otherId, COURSE_KEY)).isPresent();
        assertThatThrownBy(() -> wishlistService.addWishlist("nonexistent"))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.NOT_FOUND);
    }

    @DisplayName("별칭으로 추가한 찜은 표준 강좌 키로 반환하고 조회한다")
    @Test
    @WithMockUser(username = "wishlist-alias-first@example.invalid")
    void firstPutViaAliasReturnsCanonicalWishlistAndAppearsInGet() {
        long ownerId = createUser("wishlist-alias-first@example.invalid");

        var added = wishlistService.addWishlist(EQUIVALENT_KEY);

        assertThat(added.courseKey()).isEqualTo(COURSE_KEY);
        assertThat(added.courseName()).isEqualTo("자료구조");
        assertThat(wishlists.findByUserId(ownerId)).singleElement()
                .extracting(Wishlist::getCourseKey).isEqualTo(COURSE_KEY);
        assertThat(wishlistService.getMyWishlist()).containsExactly(added);
    }

    @DisplayName("기존 찜의 별칭을 수정해도 식별자와 날짜를 유지한다")
    @Test
    @WithMockUser(username = "wishlist-existing-alias@example.invalid")
    void putRepairsLegacyAliasWithoutChangingRowIdentityOrDates() {
        long ownerId = createUser("wishlist-existing-alias@example.invalid");
        wishlists.save(Wishlist.builder().userId(ownerId).courseKey(EQUIVALENT_KEY).build());
        Wishlist existing = wishlists.findByUserIdAndCourseKey(ownerId, EQUIVALENT_KEY).orElseThrow();

        var repaired = wishlistService.addWishlist(COURSE_KEY);
        var repeated = wishlistService.addWishlist(EQUIVALENT_KEY);

        assertThat(repaired.courseKey()).isEqualTo(COURSE_KEY);
        assertThat(repaired.id()).isEqualTo(existing.getId());
        assertThat(repaired.createdAt()).isEqualTo(existing.getCreatedAt());
        assertThat(repeated).isEqualTo(repaired);
        Wishlist saved = wishlists.findByUserIdAndCourseKey(ownerId, COURSE_KEY).orElseThrow();
        assertThat(saved.getCourseKey()).isEqualTo(COURSE_KEY);
        assertThat(saved.getUpdatedAt()).isEqualTo(existing.getUpdatedAt());
        assertThat(wishlistService.getMyWishlist()).containsExactly(repaired);
    }

    @DisplayName("별칭으로 찜을 토글하면 표준 강좌 키로 저장하고 다시 해제한다")
    @Test
    @WithMockUser(username = "wishlist-legacy-post@example.invalid")
    void legacyPostStillTogglesButStoresCanonicalKey() {
        long ownerId = createUser("wishlist-legacy-post@example.invalid");

        assertThat(wishlistService.toggleWishlist(EQUIVALENT_KEY).isWished()).isTrue();
        assertThat(wishlists.findByUserId(ownerId)).singleElement()
                .extracting(Wishlist::getCourseKey).isEqualTo(COURSE_KEY);
        assertThat(wishlistService.getMyWishlist()).singleElement()
                .extracting(response -> response.courseKey()).isEqualTo(COURSE_KEY);

        assertThat(wishlistService.toggleWishlist(EQUIVALENT_KEY).isWished()).isFalse();
        assertThat(wishlists.findByUserId(ownerId)).isEmpty();
    }

    @DisplayName("찜 추가와 해제에는 인증이 필요하다")
    @Test
    void writesRequireAuthentication() {
        assertThatThrownBy(() -> wishlistService.addWishlist(COURSE_KEY))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.AUTHENTICATION_REQUIRED);
        assertThatThrownBy(() -> wishlistService.removeWishlist(COURSE_KEY))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.AUTHENTICATION_REQUIRED);
    }

    private long createUser(String email) {
        return users.save(User.builder().name("좋아요 테스트 사용자").email(email).role(Role.USER).build()).getId();
    }

    private void runConcurrently(Runnable first, Runnable second) throws Exception {
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var firstCall = executor.submit(() -> runAsUser(first, ready, start, authentication));
            var secondCall = executor.submit(() -> runAsUser(second, ready, start, authentication));
            boolean workersReady = ready.await(5, TimeUnit.SECONDS);
            start.countDown();
            assertThat(workersReady).isTrue();
            firstCall.get(10, TimeUnit.SECONDS);
            secondCall.get(10, TimeUnit.SECONDS);
        }
    }

    private Void runAsUser(
            Runnable action,
            CountDownLatch ready,
            CountDownLatch start,
            Authentication authentication
    ) throws InterruptedException {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        try {
            ready.countDown();
            assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
            action.run();
            return null;
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
