package bhoon.sugang_helper.academic.crawling.controller;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import bhoon.sugang_helper.academic.course.enums.SemesterType;
import bhoon.sugang_helper.academic.crawling.dto.result.CrawlTargetInfo;
import bhoon.sugang_helper.academic.crawling.service.CourseCrawlerService;
import bhoon.sugang_helper.academic.crawling.service.CourseCrawlerTargetService;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.common.web.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.BDDMockito.BDDMyOngoingStubbing;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class AdminCourseControllerTest {

    private static final String BASE_PATH = "/api/v1/admin/courses/crawl";
    private static final String YEAR = "2026";
    private static final String SEMESTER = "U211600010";

    @Mock
    private CourseCrawlerService crawler;

    @Mock
    private CourseCrawlerTargetService targets;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new AdminCourseController(crawler, targets))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void returnsConflictWhenManualCrawlIsSkipped(boolean explicitTarget) throws Exception {
        crawlResult(explicitTarget).willReturn(false);

        mvc.perform(request(explicitTarget))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("C006"))
                .andExpect(jsonPath("$.message").value("이미 강의 수집이 진행 중입니다. 완료된 후 다시 시도해 주세요."));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void keepsExistingResponseWhenManualCrawlSucceeds(boolean explicitTarget) throws Exception {
        crawlResult(explicitTarget).willReturn(true);

        mvc.perform(request(explicitTarget))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(explicitTarget
                        ? "년도 2026, 학기 1학기 크롤링 작업을 실행했습니다."
                        : "강의 크롤링 작업을 실행했습니다."));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void keepsExistingErrorWhenManualCrawlFails(boolean explicitTarget) throws Exception {
        crawlResult(explicitTarget).willThrow(new CustomException(ErrorCode.CRAWLER_CONNECTION_ERROR));

        mvc.perform(request(explicitTarget))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("C001"));
    }

    private BDDMyOngoingStubbing<Boolean> crawlResult(boolean explicitTarget) {
        if (!explicitTarget) {
            return given(crawler.crawlAndSaveCourses());
        }
        given(targets.normalizeTarget(YEAR, SEMESTER))
                .willReturn(new CrawlTargetInfo(YEAR, SemesterType.FIRST_SEMESTER));
        return given(crawler.crawlAndSaveCourses(YEAR, SEMESTER));
    }

    private MockHttpServletRequestBuilder request(boolean explicitTarget) {
        if (!explicitTarget) {
            return post(BASE_PATH);
        }
        return post(BASE_PATH + "/target").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"year":"2026","semester":"U211600010"}
                        """);
    }
}
