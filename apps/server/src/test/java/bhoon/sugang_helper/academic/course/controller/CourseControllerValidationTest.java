package bhoon.sugang_helper.academic.course.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import bhoon.sugang_helper.academic.course.dto.request.CourseSearchCondition;
import bhoon.sugang_helper.academic.course.dto.request.ScheduleCondition;
import bhoon.sugang_helper.academic.course.enums.CourseDayOfWeek;
import bhoon.sugang_helper.academic.course.service.CourseService;
import bhoon.sugang_helper.academic.crawling.controller.CourseSearchTargetController;
import bhoon.sugang_helper.academic.crawling.dto.response.SearchDefaultSemesterResponse;
import bhoon.sugang_helper.academic.crawling.service.CourseCrawlerTargetService;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.common.web.GlobalExceptionHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.SliceImpl;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

@ExtendWith(MockitoExtension.class)
class CourseControllerValidationTest {

    private static final String COURSE_DIRECTION_FIELD = "courseDirection";
    private static final String SELECTED_SCHEDULES_FIELD = "selectedSchedules";
    private static final String STATUSES_FIELD = "statuses";
    private static final String SEARCH_PATH = "/api/v1/courses/search";

    @Mock
    private CourseService courseService;

    @Mock
    private CourseCrawlerTargetService crawlerTargetService;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new CourseController(courseService), new CourseSearchTargetController(crawlerTargetService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .build();
    }

    @Test
    @DisplayName("길이 제한을 넘는 검색어는 검색 서비스 호출 전에 거부한다")
    void rejectsOversizedTextAndDoesNotInvokeSearch() throws Exception {

        mockMvc.perform(post(SEARCH_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + "x".repeat(101) + "\"}"))
                .andExpect(status().isBadRequest());

        verify(courseService, never()).searchCourses(any(CourseSearchCondition.class), any());
    }

    @Test
    @DisplayName("지원하지 않는 대상 학년을 거부한다")
    void rejectsUnknownTargetGrade() throws Exception {

        mockMvc.perform(post(SEARCH_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetGrades\":[\"NOT_A_GRADE\"]}"))
                .andExpect(status().isBadRequest());

        verify(courseService, never()).searchCourses(any(CourseSearchCondition.class), any());
    }

    @Test
    @DisplayName("조건 개수 제한을 넘는 공개 검색은 서비스 호출 전에 거부한다")
    void rejectsUnboundedPublicPredicateInputsWithoutInvokingSearch() throws Exception {

        List<String> tooManyStatuses = Collections.nCopies(21, "일반");
        List<ScheduleCondition> tooManySchedules = Collections.nCopies(85,
                new ScheduleCondition(CourseDayOfWeek.MONDAY, "08:00", "09:00"));
        List<Map<String, Object>> invalidBodies = List.of(
                Map.of(STATUSES_FIELD, tooManyStatuses),
                Map.of(STATUSES_FIELD, List.of("x".repeat(51))),
                Map.of(SELECTED_SCHEDULES_FIELD, tooManySchedules),
                Map.of(COURSE_DIRECTION_FIELD, "x".repeat(501)),
                Map.of(COURSE_DIRECTION_FIELD, "a,b,c,d,e,f,g,h,i,j,k"),
                Map.of(COURSE_DIRECTION_FIELD, "x".repeat(101)));


        for (Map<String, Object> body : invalidBodies) {
            mockMvc.perform(post(SEARCH_PATH)
                            .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(body)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_INPUT.getCode()));
        }

        verify(courseService, never()).searchCourses(any(CourseSearchCondition.class), any());
    }

    @Test
    @DisplayName("공강 시간표에서 월요일부터 토요일까지 84칸을 모두 선택해 검색할 수 있다")
    void acceptsAllTimetableSlots() throws Exception {

        List<ScheduleCondition> schedules = List.of(CourseDayOfWeek.MONDAY, CourseDayOfWeek.TUESDAY,
                        CourseDayOfWeek.WEDNESDAY, CourseDayOfWeek.THURSDAY, CourseDayOfWeek.FRIDAY,
                        CourseDayOfWeek.SATURDAY).stream()
                .flatMap(day -> IntStream.range(8, 22).mapToObj(hour -> new ScheduleCondition(day,
                        LocalTime.of(hour, 0).toString(), LocalTime.of(hour + 1, 0).toString())))
                .toList();
        given(courseService.searchCourses(any(CourseSearchCondition.class), any()))
                .willReturn(new SliceImpl<>(List.of(), PageRequest.of(0, 30), false));


        mockMvc.perform(post(SEARCH_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(SELECTED_SCHEDULES_FIELD, schedules))))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @DisplayName("찜 정렬 별칭은 인기순으로 처리하고 두 번째 페이지는 30건으로 고정한다")
    @ValueSource(strings = {"popular", "wishlist", "wishlistCount", "wishlist_count", "wished"})
    void acceptsWishlistSortAliasesAsCanonicalPopularSort(String sortAlias) throws Exception {

        given(courseService.searchCourses(any(CourseSearchCondition.class), any()))
                .willReturn(new SliceImpl<>(List.of(), PageRequest.of(1, 30), false));


        mockMvc.perform(post(SEARCH_PATH).param("page", "1").param("size", "1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sortBy\":\"" + sortAlias + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value(1))
                .andExpect(jsonPath("$.size").value(30));

        ArgumentCaptor<CourseSearchCondition> conditionCaptor = ArgumentCaptor.forClass(CourseSearchCondition.class);
        verify(courseService).searchCourses(conditionCaptor.capture(), eq(PageRequest.of(1, 30)));
        assertThat(conditionCaptor.getValue().getSortBy()).isEqualTo("popular");
    }

    @Test
    @DisplayName("검색 기본 학기는 기존 URL과 응답 형식을 유지한다")
    void searchDefaultSemesterKeepsItsExistingRouteAndResponse() throws Exception {

        given(crawlerTargetService.getSearchDefaultSemester()).willReturn(
                SearchDefaultSemesterResponse.of("U211600010"));


        mockMvc.perform(get("/api/v1/courses/search-default-semester"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.semester").value("U211600010"));
    }
}
