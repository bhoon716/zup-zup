package bhoon.sugang_helper.academic.crawling.service;

import bhoon.sugang_helper.academic.course.dto.external.ParsedCourse;
import bhoon.sugang_helper.academic.course.service.CourseCatalogSynchronizationService;
import bhoon.sugang_helper.academic.crawling.entity.CrawlerTermSuccess;
import bhoon.sugang_helper.academic.crawling.repository.CrawlerTermSuccessRepository;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CourseCrawlCompletionService {

    private final CourseCatalogSynchronizationService courseCatalogSynchronizationService;
    private final CrawlerRunStateService crawlerRunStateService;

    private final CrawlerTermSuccessRepository crawlerTermSuccessRepository;

    @Transactional
    public void complete(String year, String semester, List<ParsedCourse> parsedCourses) {
        if (parsedCourses.isEmpty() || parsedCourses.stream().anyMatch(course ->
                !year.equals(course.academicYear()) || !semester.equals(course.semester()))) {
            throw new CustomException(ErrorCode.CRAWLER_PARSING_ERROR, "수집 결과가 요청한 학년도·학기와 일치하지 않습니다.");
        }
        courseCatalogSynchronizationService.synchronize(parsedCourses);
        LocalDateTime completedAt = LocalDateTime.now();
        crawlerTermSuccessRepository.save(new CrawlerTermSuccess(year, semester, completedAt));
        crawlerRunStateService.markSuccess(completedAt);
    }
}
