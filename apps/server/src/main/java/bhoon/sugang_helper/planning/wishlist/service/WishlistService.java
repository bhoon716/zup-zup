package bhoon.sugang_helper.planning.wishlist.service;

import bhoon.sugang_helper.academic.api.catalog.CourseCatalog;
import bhoon.sugang_helper.academic.api.catalog.CourseSummary;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.identity.api.users.CurrentUserQuery;
import bhoon.sugang_helper.identity.api.users.UserIdentity;
import bhoon.sugang_helper.planning.wishlist.dto.response.WishlistResponse;
import bhoon.sugang_helper.planning.wishlist.dto.response.WishlistToggleResponse;
import bhoon.sugang_helper.planning.wishlist.entity.Wishlist;
import bhoon.sugang_helper.planning.wishlist.repository.WishlistRepository;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WishlistService {

    private static final String COURSE_KEY = "courseKey";
    private static final String EVENT_KEY = "event";
    private static final String USER_ID_KEY = "userId";

    private final WishlistRepository wishlistRepository;
    private final CourseCatalog courseCatalogQuery;
    private final CurrentUserQuery currentUserQuery;

    @Transactional
    public WishlistToggleResponse toggleWishlist(String requestedCourseKey) {
        UserIdentity user = currentUserQuery.requireCurrentUser();
        String courseKey = requireCourse(requestedCourseKey).courseKey();

        Wishlist existingWishlist = wishlistRepository.findByUserIdAndCourseKey(user.id(), courseKey)
                .orElse(null);
        if (existingWishlist != null) {
            wishlistRepository.delete(existingWishlist);
            logWishlistCourseRemoved(user.id(), courseKey);
            return WishlistToggleResponse.removed();
        }

        Wishlist wishlist = Wishlist.builder()
                .userId(user.id())
                .courseKey(courseKey)
                .build();
        wishlistRepository.save(wishlist);
        logWishlistCourseAdded(user.id(), courseKey);
        return WishlistToggleResponse.added();
    }

    @Transactional
    public WishlistResponse addWishlist(String courseKey) {
        UserIdentity user = currentUserQuery.requireCurrentUser();
        CourseSummary course = requireCourse(courseKey);
        String canonicalKey = course.courseKey();
        wishlistRepository.upsertCanonicalKey(user.id(), canonicalKey, LocalDateTime.now());
        Wishlist wishlist = wishlistRepository.findByOwnerAndCourseKeyForUpdate(user.id(), canonicalKey)
                .orElseThrow(() -> new IllegalStateException("저장된 좋아요를 조회할 수 없습니다."));
        return WishlistResponse.from(wishlist, course);
    }

    @Transactional
    public void removeWishlist(String courseKey) {
        UserIdentity user = currentUserQuery.requireCurrentUser();
        wishlistRepository.deleteByOwnerAndCourseKey(user.id(), courseKey);
    }

    public List<WishlistResponse> getMyWishlist() {
        UserIdentity user = currentUserQuery.requireCurrentUser();
        List<Wishlist> wishlists = wishlistRepository.findByUserId(user.id());
        if (wishlists.isEmpty()) {
            return Collections.emptyList();
        }

        Map<String, CourseSummary> courseMap = findCoursesByWishlists(wishlists);
        return wishlists.stream()
                .map(wishlist -> toWishlistResponse(wishlist, courseMap))
                .filter(response -> response != null)
                .collect(Collectors.toList());
    }

    private CourseSummary requireCourse(String courseKey) {
        return courseCatalogQuery.findWithoutSchedulesByCourseKey(courseKey)
                .orElseThrow(() -> new CustomException(ErrorCode.NOT_FOUND, "존재하지 않는 강좌입니다."));
    }

    private Map<String, CourseSummary> findCoursesByWishlists(List<Wishlist> wishlists) {
        List<String> courseKeys = wishlists.stream()
                .map(Wishlist::getCourseKey)
                .toList();

        return courseCatalogQuery.findWithoutSchedulesByCourseKeyIn(courseKeys).stream()
                .collect(Collectors.toMap(CourseSummary::courseKey, Function.identity(),
                        (existing, replacement) -> existing));
    }

    private WishlistResponse toWishlistResponse(Wishlist wishlist, Map<String, CourseSummary> courseMap) {
        CourseSummary course = courseMap.get(wishlist.getCourseKey());
        if (course == null) {
            logWishlistCourseMissing(wishlist.getCourseKey());
            return null;
        }
        return WishlistResponse.from(wishlist, course);
    }

    private void logWishlistCourseRemoved(Long userId, String courseKey) {
        log.atDebug().addKeyValue(EVENT_KEY, "wishlist_course_removed")
                .addKeyValue(USER_ID_KEY, userId)
                .addKeyValue(COURSE_KEY, courseKey)
                .log("[Wishlist] 관심 강의 제거.");
    }

    private void logWishlistCourseAdded(Long userId, String courseKey) {
        log.atDebug().addKeyValue(EVENT_KEY, "wishlist_course_added")
                .addKeyValue(USER_ID_KEY, userId)
                .addKeyValue(COURSE_KEY, courseKey)
                .log("[Wishlist] 관심 강의 추가.");
    }

    private void logWishlistCourseMissing(String courseKey) {
        log.atWarn().addKeyValue(EVENT_KEY, "wishlist_course_missing")
                .addKeyValue(COURSE_KEY, courseKey)
                .log("[Wishlist] 강의 정보가 없어 응답에서 제외.");
    }

}
