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
import bhoon.sugang_helper.academic.review.dto.response.ReviewResponse;
import bhoon.sugang_helper.academic.review.entity.CourseReview;
import bhoon.sugang_helper.academic.review.service.CourseReviewService;
import bhoon.sugang_helper.campus.announcement.controller.AdminAnnouncementController;
import bhoon.sugang_helper.campus.announcement.controller.AnnouncementController;
import bhoon.sugang_helper.campus.announcement.service.AnnouncementService;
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
import org.springframework.data.web.PagedModel;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.data.web.config.EnableSpringDataWebSupport.PageSerializationMode;
import org.springframework.data.web.config.SpringDataJacksonConfiguration.PageModule;
import org.springframework.data.web.config.SpringDataWebSettings;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class PaginationResponseContractTest {

    private static final String CONTENT = "content";
    private static final String TOTAL_PAGES = "totalPages";
    private static final String TOTAL_ELEMENTS = "totalElements";
    private static final String LAST = "last";
    private static final String SIZE = "size";
    private static final String NUMBER = "number";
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
    @DisplayName("Page API는 PagedModel을 반환하고 Slice API는 기존 계약을 유지하며 경고가 발생하지 않는다")
    void allPaginationEndpointsReturnExpectedContractWithoutWarning() throws Exception {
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
                new Endpoint(get("/api/v1/announcements"), 10, true),
                new Endpoint(get("/api/v1/admin/announcements"), 5, true),
                new Endpoint(get("/api/v1/courses/CS101/reviews"), 30, true),
                new Endpoint(get("/api/v1/feedbacks/me"), 10, true),
                new Endpoint(get("/api/v1/admin/feedbacks"), 30, true),
                new Endpoint(get("/api/v1/notifications/inbox"), 30, true),
                new Endpoint(get("/api/v1/admin/notification-deliveries/dlq"), 10, true),
                new Endpoint(post("/api/v1/courses/search").contentType(MediaType.APPLICATION_JSON).content("{}"),
                        30, false),
                new Endpoint(get("/api/v1/notifications/history"), 30, false));
        Logger logger = (Logger) LoggerFactory.getLogger(WARNING_LOGGER);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);

        try {
            for (Endpoint endpoint : endpoints) {
                String body = mvc.perform(endpoint.request())
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString();
                JsonNode actual = mapper.readTree(body);
                if (endpoint.page()) {
                    assertThat(actual).isEqualTo(expected(List.of(), 0, endpoint.size(), 0, 0));
                } else {
                    assertThat(actual.path(CONTENT).isEmpty()).isTrue();
                    assertThat(actual.path(NUMBER).asInt()).isZero();
                    assertThat(actual.path(SIZE).asInt()).isEqualTo(endpoint.size());
                    assertThat(actual.path(LAST).asBoolean()).isTrue();
                    assertThat(actual.has(TOTAL_ELEMENTS)).isFalse();
                    assertThat(actual.has(TOTAL_PAGES)).isFalse();
                    assertThat(actual.has("pageable")).isTrue();
                }
            }

            assertThat(appender.list).isEmpty();
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    @DisplayName("PagedModel은 내용과 페이지 메타데이터만 반환한다")
    void pagedModelPreservesContentAndTotals() throws Exception {
        CourseReview entity = CourseReview.builder().courseKey("CS101").userId(1L).rating(5).build();
        ReflectionTestUtils.setField(entity, "id", 1L);
        var review = ReviewResponse.from(entity, 1L);
        var first = new PageImpl<>(List.of(review), PageRequest.of(0, 1), 2);
        var last = new PageImpl<>(List.of(review), PageRequest.of(1, 1), 2);

        assertThat(json(new PagedModel<>(first))).isEqualTo(expected(List.of(review), 0, 1, 2, 2));
        assertThat(json(new PagedModel<>(last))).isEqualTo(expected(List.of(review), 1, 1, 2, 2));
        assertThat(json(new PagedModel<>(Page.empty(PageRequest.of(3, 2)))))
                .isEqualTo(expected(List.of(), 3, 2, 0, 0));
    }

    private JsonNode json(Object object) throws Exception {
        return mapper.readTree(mapper.writeValueAsString(object));
    }

    private ObjectNode expected(List<?> content, int number, int size, int totalPages, int totalElements)
            throws Exception {
        ObjectNode expected = mapper.createObjectNode();
        expected.set(CONTENT, json(content));
        expected.putObject("page").put(NUMBER, number).put(SIZE, size)
                .put(TOTAL_PAGES, totalPages).put(TOTAL_ELEMENTS, totalElements);
        return expected;
    }

    private record Endpoint(MockHttpServletRequestBuilder request, int size, boolean page) {
    }
}
