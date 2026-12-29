package bhoon.sugang_helper.academic.crawling.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import bhoon.sugang_helper.academic.crawling.dto.result.CrawlTargetInfo;
import bhoon.sugang_helper.academic.crawling.dto.request.AdminCrawlTargetRequest;
import bhoon.sugang_helper.academic.crawling.dto.response.AdminCrawlTargetResponse;
import bhoon.sugang_helper.academic.crawling.service.CourseCrawlerService;
import bhoon.sugang_helper.academic.crawling.service.CourseCrawlerTargetService;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/courses")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminCourseController {

    private final CourseCrawlerService courseCrawlerService;
    private final CourseCrawlerTargetService crawlerTargetService;

    @PutMapping("/crawl-target")
    public ResponseEntity<AdminCrawlTargetResponse> updateCrawlTarget(
            @Valid @RequestBody AdminCrawlTargetRequest request) {
        AdminCrawlTargetResponse response = crawlerTargetService.updateTarget(request.getYear(), request.getSemester());
        return ResponseEntity.ok(response);
    }

    @PostMapping("/crawl")
    public ResponseEntity<JsonNode> crawlCourses() {
        requireCompleted(courseCrawlerService.crawlAndSaveCourses());
        return ResponseEntity.ok(TextNode.valueOf("강의 크롤링 작업을 실행했습니다."));
    }

    @PostMapping("/crawl/target")
    public ResponseEntity<JsonNode> crawlCoursesByTarget(
            @Valid @RequestBody AdminCrawlTargetRequest request) {
        CrawlTargetInfo target = crawlerTargetService.normalizeTarget(request.getYear(),
                request.getSemester());
        requireCompleted(courseCrawlerService.crawlAndSaveCourses(target.year(), target.semester().getCode()));
        String message = String.format("년도 %s, 학기 %s 크롤링 작업을 실행했습니다.", target.year(),
                target.semester().getDescription());
        return ResponseEntity.ok(TextNode.valueOf(message));
    }

    private void requireCompleted(boolean completed) {
        if (!completed) {
            throw new CustomException(ErrorCode.CRAWLER_ALREADY_RUNNING);
        }
    }
}
