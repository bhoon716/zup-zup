package bhoon.sugang_helper.common.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import bhoon.sugang_helper.academic.review.controller.CourseReviewController;
import bhoon.sugang_helper.academic.review.service.CourseReviewService;
import bhoon.sugang_helper.campus.announcement.controller.AdminAnnouncementController;
import bhoon.sugang_helper.campus.announcement.controller.AnnouncementController;
import bhoon.sugang_helper.campus.announcement.enums.AnnouncementSearchType;
import bhoon.sugang_helper.campus.announcement.service.AnnouncementService;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.seatalert.notification.controller.AdminNotificationDeliveryController;
import bhoon.sugang_helper.seatalert.notification.controller.NotificationController;
import bhoon.sugang_helper.seatalert.notification.service.AdminNotificationDeliveryService;
import bhoon.sugang_helper.seatalert.notification.service.NotificationHistoryQueryService;
import bhoon.sugang_helper.support.feedback.controller.AdminFeedbackController;
import bhoon.sugang_helper.support.feedback.dto.request.AdminFeedbackSearch;
import bhoon.sugang_helper.support.feedback.enums.AdminFeedbackDeletionFilter;
import bhoon.sugang_helper.support.feedback.enums.AdminFeedbackOrder;
import bhoon.sugang_helper.support.feedback.enums.AdminFeedbackSearchType;
import bhoon.sugang_helper.support.feedback.service.AdminFeedbackService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.SliceImpl;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class FixedPageSizeContractTest {

    private static final String PAGE_PARAM = "page";
    private static final String SORT_PARAM = "sort";
    private static final String PAGE_SIZE_PATH = "$.page.size";

    @Mock private AnnouncementService announcements;

    @Mock private CourseReviewService reviews;

    @Mock private NotificationHistoryQueryService notifications;

    @Mock private AdminFeedbackService feedback;

    @Mock private AdminNotificationDeliveryService deliveries;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new AnnouncementController(announcements),
                        new AdminAnnouncementController(announcements), new CourseReviewController(reviews),
                        new NotificationController(notifications), new AdminFeedbackController(feedback),
                        new AdminNotificationDeliveryController(deliveries))
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    @DisplayName("관리자 공지는 서버 정렬을 유지하고 리뷰는 요청한 정렬을 고정 페이지 크기와 함께 전달한다")
    void preservesEndpointOrdering() throws Exception {
        PageRequest expectedAnnouncements = PageRequest.of(1, 5);
        PageRequest expectedReviews = PageRequest.of(1, 30, Sort.by("rating").ascending());
        when(announcements.getAdminAnnouncements(expectedAnnouncements))
                .thenReturn(new PageImpl<>(List.of(), expectedAnnouncements, 5));
        when(reviews.getReviews("CK1", expectedReviews))
                .thenReturn(new PageImpl<>(List.of(), expectedReviews, 30));

        mvc.perform(get("/api/v1/admin/announcements").param(PAGE_PARAM, "1").param(SORT_PARAM, "createdAt,asc"))
                .andExpect(status().isOk()).andExpect(jsonPath(PAGE_SIZE_PATH).value(5));
        mvc.perform(get("/api/v1/courses/CK1/reviews").param(PAGE_PARAM, "1").param(SORT_PARAM, "rating,asc"))
                .andExpect(status().isOk()).andExpect(jsonPath(PAGE_SIZE_PATH).value(30));

        verify(announcements).getAdminAnnouncements(expectedAnnouncements);
        verify(reviews).getReviews("CK1", expectedReviews);
    }

    @Test
    @DisplayName("지원하지 않는 리뷰 정렬은 잘못된 입력 오류로 응답한다")
    void rejectsUnknownReviewSort() throws Exception {
        var request = get("/api/v1/courses/CK1/reviews").param(SORT_PARAM, "unknown,desc");

        var result = mvc.perform(request);

        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_INPUT.getCode()));
    }

    @Test
    @DisplayName("관리자 DLQ 두 번째 페이지는 요청한 크기와 관계없이 10건씩 조회한다")
    void fixesDlqSizeAndOffset() throws Exception {

        when(deliveries.getDeadLetters(any()))
                .thenAnswer(invocation -> new PageImpl<>(List.of(), invocation.getArgument(0), 21));

        mvc.perform(get("/api/v1/admin/notification-deliveries/dlq").param(PAGE_PARAM, "1").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(PAGE_SIZE_PATH).value(10))
                .andExpect(jsonPath("$.page.number").value(1))
                .andExpect(jsonPath("$.page.totalElements").value(21))
                .andExpect(jsonPath("$.page.totalPages").value(3));
        verify(deliveries).getDeadLetters(PageRequest.of(1, 10));
    }

    @Test
    @DisplayName("클라이언트 크기로 고정 페이지 크기나 offset을 바꿀 수 없다")
    void clientSizeCannotChangePageSizeOrOffset() throws Exception {

        when(announcements.getPublicAnnouncements(isNull(), any(), any()))
                .thenAnswer(invocation -> new PageImpl<>(List.of(), invocation.getArgument(2), 100));

        int page = 1;
        mvc.perform(get("/api/v1/announcements").param(PAGE_PARAM, Integer.toString(page))
                        .param("size", "invalid").param(SORT_PARAM, "createdAt,asc"))
                .andExpect(status().isOk()).andExpect(jsonPath(PAGE_SIZE_PATH).value(10))
                .andExpect(jsonPath("$.page.number").value(page))
                .andExpect(jsonPath("$.page.totalElements").value(100))
                .andExpect(jsonPath("$.page.totalPages").value(10));
        verify(announcements).getPublicAnnouncements(null, AnnouncementSearchType.TITLE_CONTENT,
                PageRequest.of(page, 10, Sort.by("createdAt").ascending()));
    }

    @Test
    @DisplayName("알림과 필터된 관리자 피드백의 페이지 크기를 고정한다")
    void fixesNotificationAndFilteredAdminFeedbackSizes() throws Exception {

        PageRequest expected = PageRequest.of(2, 30, Sort.by("createdAt").ascending());
        when(notifications.findForCurrentUser(expected)).thenReturn(new SliceImpl<>(List.of(), expected, true));
        var search = new AdminFeedbackSearch("답변", AdminFeedbackSearchType.TITLE_CONTENT_REPLY);
        when(feedback.getFeedbacksForAdmin(
                expected, AdminFeedbackDeletionFilter.DELETED, AdminFeedbackOrder.NEWEST, search))
                .thenReturn(new PageImpl<>(List.of(), expected, 100));

        for (String path : List.of("/api/v1/notifications/history", "/api/v1/admin/feedbacks")) {
            String metadata = path.endsWith("/history") ? "$" : "$.page";
            mvc.perform(get(path).param("size", "1").param(PAGE_PARAM, "2").param(SORT_PARAM, "createdAt,asc")
                            .param("deletion", "DELETED").param("keyword", " 답변 ")
                            .param("searchType", "TITLE_CONTENT_REPLY"))
                    .andExpect(status().isOk()).andExpect(jsonPath(metadata + ".size").value(30))
                    .andExpect(jsonPath(metadata + ".number").value(2));
        }
        verify(notifications).findForCurrentUser(expected);
        verify(feedback).getFeedbacksForAdmin(expected, AdminFeedbackDeletionFilter.DELETED, AdminFeedbackOrder.NEWEST,
                search);
    }
}
