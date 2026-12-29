package bhoon.sugang_helper.academic.review.controller;

import bhoon.sugang_helper.academic.review.dto.request.ReviewCreateRequest;
import bhoon.sugang_helper.academic.review.dto.request.ReviewUpdateRequest;
import bhoon.sugang_helper.academic.review.dto.response.ReviewResponse;
import bhoon.sugang_helper.academic.review.service.CourseReviewService;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.common.api.web.PageableGuard;
import jakarta.validation.Valid;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/courses")
@RequiredArgsConstructor
public class CourseReviewController {

    private static final Set<String> SORT_FIELDS = Set.of(
            "createdAt", "updatedAt", "rating", "likeCount", "dislikeCount", "id", "courseKey");

    private final CourseReviewService reviewService;

    @PostMapping("/{courseKey}/reviews")
    public ResponseEntity<ReviewResponse> createReview(
            @PathVariable String courseKey,
            @Valid @RequestBody ReviewCreateRequest request) {
        ReviewResponse response = reviewService.createReview(courseKey, request);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{courseKey}/reviews")
    public ResponseEntity<PagedModel<ReviewResponse>> getReviews(
            @PathVariable String courseKey,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "createdAt,desc") String[] sort) {
        Pageable pageRequest = reviewPage(page, sort);
        Page<ReviewResponse> response = reviewService.getReviews(courseKey, pageRequest);
        return ResponseEntity.ok(new PagedModel<>(response));
    }

    private Pageable reviewPage(int page, String[] sort) {
        if (sort == null || sort.length == 0 || sort[0].isBlank()) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "정렬 기준은 비어 있을 수 없습니다.");
        }
        String sortProperty = sort[0];
        if (!SORT_FIELDS.contains(sortProperty) || sort.length > 2) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "지원하지 않는 리뷰 정렬 기준입니다.");
        }
        Sort.Direction direction;
        try {
            direction = sort.length > 1 ? Sort.Direction.fromString(sort[1]) : Sort.Direction.DESC;
        } catch (IllegalArgumentException e) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "정렬 방향은 asc 또는 desc만 지원합니다.");
        }
        return PageableGuard.fixedSize(page, PageableGuard.PAGE_SIZE, Sort.by(direction, sortProperty));
    }

    @PutMapping("/reviews/{reviewId}")
    public ResponseEntity<ReviewResponse> updateReview(
            @PathVariable Long reviewId,
            @Valid @RequestBody ReviewUpdateRequest request) {
        ReviewResponse response = reviewService.updateReview(reviewId, request);
        return ResponseEntity.ok(response);
    }
}
