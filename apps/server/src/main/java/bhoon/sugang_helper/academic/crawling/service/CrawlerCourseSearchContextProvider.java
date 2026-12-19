package bhoon.sugang_helper.academic.crawling.service;

import bhoon.sugang_helper.academic.course.dto.result.CourseSearchContext;
import bhoon.sugang_helper.academic.crawling.dto.result.CrawlTargetInfo;
import bhoon.sugang_helper.academic.crawling.entity.CrawlerTermSuccess;
import bhoon.sugang_helper.academic.crawling.repository.CrawlerTermSuccessRepository;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CrawlerCourseSearchContextProvider {

    private final CourseCrawlerTargetService crawlerTargetService;
    private final CrawlerTermSuccessRepository crawlerTermSuccessRepository;

    @Transactional(readOnly = true)
    public CourseSearchContext getCurrentContext() {
        CrawlTargetInfo target = crawlerTargetService.getCurrentTargetValue();
        return new CourseSearchContext(target.year(), target.semester());
    }

    @Transactional(readOnly = true)
    public Map<String, LocalDateTime> findLastSuccessByTerms(Set<String> termKeys) {
        if (termKeys.isEmpty()) {
            return Map.of();
        }
        return crawlerTermSuccessRepository.findAllById(termKeys).stream()
                .collect(Collectors.toMap(CrawlerTermSuccess::getTermKey, CrawlerTermSuccess::getLastSuccessAt));
    }
}
