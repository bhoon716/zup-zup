package bhoon.sugang_helper.academic.crawling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import bhoon.sugang_helper.academic.course.enums.SemesterType;
import bhoon.sugang_helper.academic.crawling.dto.result.CrawlTargetInfo;
import bhoon.sugang_helper.academic.crawling.entity.CrawlerSetting;
import bhoon.sugang_helper.academic.crawling.repository.CrawlerSettingRepository;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class CourseCrawlerTargetServiceTest {

    private static final String ACADEMIC_YEAR = "2026";

    @Mock
    private CrawlerSettingRepository crawlerSettingRepository;

    @InjectMocks
    private CourseCrawlerTargetService crawlerTargetService;

    @Test
    @DisplayName("저장된 수집 학기가 검색 기본 학기와 크롤링 대상에 반영된다")
    void usesSavedTargetForSearchAndCrawling() {
        CrawlerSetting setting = CrawlerSetting.builder()
                .targetYear(ACADEMIC_YEAR)
                .targetSemester(SemesterType.SUMMER_SESSION.getCode())
                .build();
        given(crawlerSettingRepository.findTopByOrderByIdAsc()).willReturn(Optional.of(setting));
        ReflectionTestUtils.setField(crawlerTargetService, "defaultSemester", SemesterType.FIRST_SEMESTER.getCode());

        var response = crawlerTargetService.getSearchDefaultSemester();
        CrawlTargetInfo target = crawlerTargetService.getCurrentTargetValue();

        assertThat(response.getAcademicYear()).isEqualTo(ACADEMIC_YEAR);
        assertThat(response.getSemester()).isEqualTo(SemesterType.SUMMER_SESSION.getCode());
        assertThat(target.year()).isEqualTo(ACADEMIC_YEAR);
        assertThat(target.semester()).isEqualTo(SemesterType.SUMMER_SESSION);
    }

    @Test
    @DisplayName("설정이 없으면 관리자 화면과 검색, 수집 모두 기본값을 사용하고 저장하지 않는다")
    void readsDefaultsWithoutPersistingMissingSettings() {
        ReflectionTestUtils.setField(crawlerTargetService, "defaultYear", ACADEMIC_YEAR);
        ReflectionTestUtils.setField(crawlerTargetService, "defaultSemester", SemesterType.FIRST_SEMESTER.getCode());
        given(crawlerSettingRepository.findTopByOrderByIdAsc()).willReturn(Optional.empty());

        var snapshot = crawlerTargetService.findCurrentAdminSnapshot();
        var response = crawlerTargetService.getSearchDefaultSemester();
        CrawlTargetInfo target = crawlerTargetService.getCurrentTargetValue();

        assertThat(snapshot.year()).isEqualTo(ACADEMIC_YEAR);
        assertThat(snapshot.semester()).isEqualTo(SemesterType.FIRST_SEMESTER.getCode());
        assertThat(response.getAcademicYear()).isEqualTo(ACADEMIC_YEAR);
        assertThat(response.getSemester()).isEqualTo(SemesterType.FIRST_SEMESTER.getCode());
        assertThat(target.year()).isEqualTo(ACADEMIC_YEAR);
        assertThat(target.semester()).isEqualTo(SemesterType.FIRST_SEMESTER);
        verify(crawlerSettingRepository, never()).save(any(CrawlerSetting.class));
    }
}
