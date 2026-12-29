package bhoon.sugang_helper.planning.wishlist.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;

import bhoon.sugang_helper.academic.api.catalog.CourseSummary;
import bhoon.sugang_helper.academic.course.service.CourseCatalogQueryService;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.identity.api.users.UserIdentity;
import bhoon.sugang_helper.identity.user.service.UserIdentityQueryService;
import bhoon.sugang_helper.planning.wishlist.dto.response.WishlistResponse;
import bhoon.sugang_helper.planning.wishlist.entity.Wishlist;
import bhoon.sugang_helper.planning.wishlist.repository.WishlistRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WishlistServiceTest {

    private static final String COURSE_KEY = "2024:1:12345:01";

    @InjectMocks
    private WishlistService wishlistService;

    @Mock
    private WishlistRepository wishlistRepository;

    @Mock
    private CourseCatalogQueryService courseCatalogQuery;

    @Mock
    private UserIdentityQueryService userIdentityQuery;

    @DisplayName("찜 토글 시 - 없는 강좌면 예외 발생")
    @Test
    void toggleWishlist_CourseNotFound_ThrowsException() {

        given(userIdentityQuery.requireCurrentUser()).willReturn(new UserIdentity(1L, false));
        given(courseCatalogQuery.findWithoutSchedulesByCourseKey(COURSE_KEY)).willReturn(Optional.empty());

        assertThatThrownBy(() -> wishlistService.toggleWishlist(COURSE_KEY))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.NOT_FOUND);
    }

    @Test
    @DisplayName("내 찜 목록 조회 - 중복 courseKey를 기존 강의로 병합한다")
    void getMyWishlist_DuplicateCourseKey_KeepsExistingCourse() {

        UserIdentity user = new UserIdentity(1L, false);
        Wishlist wishlist = Wishlist.builder().userId(1L).courseKey(COURSE_KEY).build();
        CourseSummary existingCourse = summary(COURSE_KEY, "Existing Course", 30, 10);
        CourseSummary replacementCourse = summary(COURSE_KEY, "Replacement Course", 30, 20);

        given(userIdentityQuery.requireCurrentUser()).willReturn(user);
        given(wishlistRepository.findByUserId(1L)).willReturn(List.of(wishlist));
        given(courseCatalogQuery.findWithoutSchedulesByCourseKeyIn(anyList())).willReturn(List.of(existingCourse, replacementCourse));

        List<WishlistResponse> result = wishlistService.getMyWishlist();

        assertThat(result).singleElement().satisfies(response ->
                assertThat(response.courseName()).isEqualTo("Existing Course"));
    }

    private CourseSummary summary(String key, String name, int capacity, int current) {
        return new CourseSummary(key, "SUBJECT", "01", name, "Professor", capacity, current,
                "2026", "U211600010", "전공필수", "3", "월 1-A", "Room", List.of());
    }
}
