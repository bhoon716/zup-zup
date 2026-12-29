package bhoon.sugang_helper.common.api.web;

import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

public final class PageableGuard {

    private static final Logger log = LoggerFactory.getLogger(PageableGuard.class);

    public static final int PAGE_SIZE = 30;
    public static final int DEFAULT_MAX_PAGE_SIZE = 100;
    public static final long DEFAULT_MAX_OFFSET = 10_000;

    private PageableGuard() {
        throw new IllegalStateException("유틸리티 클래스는 인스턴스를 생성할 수 없습니다.");
    }

    public static Pageable fixedSize(Pageable pageable) {
        return fixedSize(pageable, PAGE_SIZE);
    }

    public static Pageable fixedSize(Pageable pageable, int pageSize) {
        if (pageable == null || !pageable.isPaged()) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "페이지 번호는 0 이상이어야 합니다.");
        }
        return fixedSize(pageable.getPageNumber(), pageSize, pageable.getSort());
    }

    public static Pageable fixedSize(int page, int pageSize, Sort sort) {
        if (page < 0) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "페이지 번호는 0 이상이어야 합니다.");
        }
        return requireBounded(PageRequest.of(page, pageSize, sort), pageSize, DEFAULT_MAX_OFFSET);
    }

    public static Pageable requireBounded(Pageable pageable) {
        return requireBounded(pageable, DEFAULT_MAX_PAGE_SIZE, DEFAULT_MAX_OFFSET);
    }

    public static Pageable requireBounded(Pageable pageable, int maxPageSize, long maxOffset) {
        if (pageable == null || !pageable.isPaged() || pageable.getPageNumber() < 0 || pageable.getPageSize() < 1
                || pageable.getPageSize() > maxPageSize || pageable.getOffset() > maxOffset) {
            logApiPageLimitRejected();
            throw new CustomException(ErrorCode.INVALID_INPUT,
                    "페이지 크기는 1~" + maxPageSize + ", offset은 " + maxOffset + " 이하로 요청해주세요.");
        }
        return pageable;
    }

    private static void logApiPageLimitRejected() {
        log.atDebug().addKeyValue("event", "api_page_limit_rejected")
                .addKeyValue("reason", "PAGEABLE_LIMIT")
                .log("[API] 페이지 범위를 벗어난 요청 거절.");
    }

}
