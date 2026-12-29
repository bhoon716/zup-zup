package bhoon.sugang_helper.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import bhoon.sugang_helper.academic.course.controller.CourseController;
import bhoon.sugang_helper.academic.course.service.CourseService;
import bhoon.sugang_helper.academic.review.controller.CourseReviewController;
import bhoon.sugang_helper.academic.review.service.CourseReviewService;
import bhoon.sugang_helper.campus.announcement.controller.AdminAnnouncementController;
import bhoon.sugang_helper.campus.announcement.controller.AnnouncementController;
import bhoon.sugang_helper.campus.announcement.service.AnnouncementService;
import bhoon.sugang_helper.common.api.response.PageResponse;
import bhoon.sugang_helper.common.api.response.SliceResponse;
import bhoon.sugang_helper.seatalert.notification.controller.AdminNotificationDeliveryController;
import bhoon.sugang_helper.seatalert.notification.controller.NotificationController;
import bhoon.sugang_helper.seatalert.notification.controller.SeatInboxController;
import bhoon.sugang_helper.seatalert.notification.service.AdminNotificationDeliveryService;
import bhoon.sugang_helper.seatalert.notification.service.NotificationHistoryQueryService;
import bhoon.sugang_helper.seatalert.notification.service.SeatInboxService;
import bhoon.sugang_helper.support.feedback.controller.AdminFeedbackController;
import bhoon.sugang_helper.support.feedback.controller.FeedbackController;
import bhoon.sugang_helper.support.feedback.service.AdminFeedbackService;
import bhoon.sugang_helper.support.feedback.service.FeedbackService;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.SliceImpl;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.data.web.config.EnableSpringDataWebSupport.PageSerializationMode;
import org.springframework.data.web.config.SpringDataJacksonConfiguration.PageModule;
import org.springframework.data.web.config.SpringDataWebSettings;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class PaginationResponseContractTest {

    private static final String CONTENT = "content";
    private static final String TOTAL_PAGES = "totalPages";
    private static final String TOTAL_ELEMENTS = "totalElements";
    private static final String PAGEABLE = "pageable";
    private static final String SORT = "sort";
    private static final String FIRST = "first";
    private static final String LAST = "last";
    private static final String SIZE = "size";
    private static final String NUMBER = "number";
    private static final String EMPTY = "empty";
    private static final String WARNING_LOGGER =
            "org.springframework.data.web.config.SpringDataJacksonConfiguration$PageModule$WarningLoggingModifier";

    private final ObjectMapper mapper = new ObjectMapper()
            .registerModule(new PageModule(new SpringDataWebSettings(PageSerializationMode.DIRECT)));

    @Mock private AnnouncementService announcements;
    @Mock private CourseReviewService reviews;
    @Mock private CourseService courses;
    @Mock private FeedbackService feedback;
    @Mock private AdminFeedbackService adminFeedback;
    @Mock private SeatInboxService inbox;
    @Mock private AdminNotificationDeliveryService deliveries;
    @Mock private NotificationHistoryQueryService notifications;

    @Test
    @DisplayName("모든 페이지·슬라이스 API가 기존 JSON 구조를 유지하고 PageImpl 직렬화 경고를 발생시키지 않는다")
    void allPaginationEndpointsPreserveWireContractWithoutWarning() throws Exception {
        when(announcements.getPublicAnnouncements(any(), any(), any()))
                .thenAnswer(invocation -> Page.empty(invocation.getArgument(2)));
        when(announcements.getAdminAnnouncements(any()))
                .thenAnswer(invocation -> Page.empty(invocation.getArgument(0)));
        when(reviews.getReviews(any(), any()))
                .thenAnswer(invocation -> Page.empty(invocation.getArgument(1)));
        when(feedback.getMyFeedbacksForCurrentUser(any()))
                .thenAnswer(invocation -> Page.empty(invocation.getArgument(0)));
        when(adminFeedback.getFeedbacksForAdmin(any(), any(), any(), any()))
                .thenAnswer(invocation -> Page.empty(invocation.getArgument(0)));
        when(inbox.getInbox(any(), any(), any(), any(), any(), any(), anyInt()))
                .thenReturn(Page.empty(PageRequest.of(0, 30, Sort.by("occurredAt", "id").descending())));
        when(deliveries.getDeadLetters(any()))
                .thenAnswer(invocation -> Page.empty(invocation.getArgument(0)));
        when(courses.searchCourses(any(), any()))
                .thenAnswer(invocation -> new SliceImpl<>(List.of(), invocation.getArgument(1), false));
        when(notifications.findForCurrentUser(any()))
                .thenAnswer(invocation -> new SliceImpl<>(List.of(), invocation.getArgument(0), false));

        MockMvc mvc = MockMvcBuilders.standaloneSetup(new AnnouncementController(announcements),
                        new AdminAnnouncementController(announcements), new CourseReviewController(reviews),
                        new FeedbackController(feedback), new AdminFeedbackController(adminFeedback),
                        new SeatInboxController(inbox), new AdminNotificationDeliveryController(deliveries),
                        new CourseController(courses), new NotificationController(notifications))
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        List<Endpoint> endpoints = List.of(
                new Endpoint(get("/api/v1/announcements"), 10, false, true),
                new Endpoint(get("/api/v1/admin/announcements"), 5, false, true),
                new Endpoint(get("/api/v1/courses/CS101/reviews"), 30, true, true),
                new Endpoint(get("/api/v1/feedbacks/me"), 10, true, true),
                new Endpoint(get("/api/v1/admin/feedbacks"), 30, false, true),
                new Endpoint(get("/api/v1/notifications/inbox"), 30, true, true),
                new Endpoint(get("/api/v1/admin/notification-deliveries/dlq"), 10, false, true),
                new Endpoint(post("/api/v1/courses/search").contentType(MediaType.APPLICATION_JSON).content("{}"),
                        30, false, false),
                new Endpoint(get("/api/v1/notifications/history"), 30, false, false));
        Logger logger = (Logger) LoggerFactory.getLogger(WARNING_LOGGER);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);

        try {
            for (Endpoint endpoint : endpoints) {
                String body = mvc.perform(endpoint.request())
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString();
                ObjectNode expected = expectedPaged(List.of(), 0, endpoint.size(), endpoint.sorted(), true);
                if (endpoint.page()) {
                    expected.put(TOTAL_PAGES, 0).put(TOTAL_ELEMENTS, 0);
                }

                assertThat(mapper.readTree(body)).isEqualTo(expected);
            }

            assertThat(appender.list).isEmpty();
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    @DisplayName("정렬된 첫 페이지와 마지막 페이지는 총량과 현재 페이지 정보를 보존한다")
    void pagePreservesFirstAndLastPageWithTotals() throws Exception {
        Page<String> first = new PageImpl<>(List.of("a", "b"),
                PageRequest.of(0, 2, Sort.by("id").ascending()), 3);
        Page<String> last = new PageImpl<>(List.of("c"), PageRequest.of(1, 2), 3);

        assertThat(json(PageResponse.from(first))).isEqualTo(
                expectedPaged(List.of("a", "b"), 0, 2, true, false)
                        .put(TOTAL_PAGES, 2).put(TOTAL_ELEMENTS, 3));
        assertThat(json(PageResponse.from(last))).isEqualTo(
                expectedPaged(List.of("c"), 1, 2, false, true)
                        .put(TOTAL_PAGES, 2).put(TOTAL_ELEMENTS, 3));
    }

    @Test
    @DisplayName("범위를 넘는 빈 페이지와 페이지 미지정 응답도 기존 계약을 보존한다")
    void emptyPagePreservesMetadataAndUnpagedSentinel() throws Exception {
        Page<String> empty = Page.empty(PageRequest.of(3, 2));
        Page<String> unpaged = Page.empty();

        assertThat(json(PageResponse.from(empty))).isEqualTo(
                expectedPaged(List.of(), 3, 2, false, true)
                        .put(TOTAL_PAGES, 0).put(TOTAL_ELEMENTS, 0));

        ObjectNode expectedUnpaged = expectedContent(List.of(), 0, 0, false, true);
        expectedUnpaged.put(PAGEABLE, "INSTANCE").put(TOTAL_PAGES, 1).put(TOTAL_ELEMENTS, 0);
        assertThat(json(PageResponse.from(unpaged))).isEqualTo(expectedUnpaged);
    }

    @Test
    @DisplayName("슬라이스는 다음 페이지 여부를 보존하고 총량 필드를 노출하지 않는다")
    void slicePreservesLastWithoutTotals() throws Exception {
        var first = new SliceImpl<>(List.of("a", "b"), PageRequest.of(0, 2), true);
        var last = new SliceImpl<>(List.of("c"), PageRequest.of(1, 2, Sort.by("id")), false);

        assertThat(json(SliceResponse.from(first))).isEqualTo(
                expectedPaged(List.of("a", "b"), 0, 2, false, false));
        assertThat(json(SliceResponse.from(last))).isEqualTo(
                expectedPaged(List.of("c"), 1, 2, true, true));
    }

    private JsonNode json(Object object) throws Exception {
        return mapper.readTree(mapper.writeValueAsString(object));
    }

    private ObjectNode expectedPaged(List<String> content, int number, int size, boolean sorted, boolean last) {
        ObjectNode expected = expectedContent(content, number, size, sorted, last);
        ObjectNode pageable = mapper.createObjectNode()
                .put("pageNumber", number)
                .put("pageSize", size)
                .put("offset", number * size)
                .put("unpaged", false)
                .put("paged", true);
        pageable.set(SORT, expectedSort(sorted));
        expected.set(PAGEABLE, pageable);
        return expected;
    }

    private ObjectNode expectedContent(List<String> content, int number, int size, boolean sorted, boolean last) {
        ObjectNode expected = mapper.createObjectNode()
                .put(FIRST, number == 0)
                .put(LAST, last)
                .put(SIZE, size)
                .put(NUMBER, number)
                .put("numberOfElements", content.size())
                .put(EMPTY, content.isEmpty());
        expected.set(CONTENT, mapper.valueToTree(content));
        expected.set(SORT, expectedSort(sorted));
        return expected;
    }

    private ObjectNode expectedSort(boolean sorted) {
        return mapper.createObjectNode().put(EMPTY, !sorted).put("sorted", sorted).put("unsorted", !sorted);
    }

    private record Endpoint(MockHttpServletRequestBuilder request, int size, boolean sorted, boolean page) {
    }
}
