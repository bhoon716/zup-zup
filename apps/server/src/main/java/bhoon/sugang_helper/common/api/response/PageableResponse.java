package bhoon.sugang_helper.common.api.response;

import com.fasterxml.jackson.annotation.JsonValue;
import org.springframework.data.domain.Pageable;

public sealed interface PageableResponse permits PageableResponse.Paged, PageableResponse.Unpaged {

    static PageableResponse from(Pageable pageable) {
        if (pageable.isUnpaged()) {
            return Unpaged.INSTANCE;
        }

        return new Paged(pageable.getPageNumber(), pageable.getPageSize(), SortResponse.from(pageable.getSort()),
                pageable.getOffset(), pageable.isUnpaged(), pageable.isPaged());
    }

    record Paged(int pageNumber, int pageSize, SortResponse sort, long offset,
                 boolean unpaged, boolean paged) implements PageableResponse {
    }

    enum Unpaged implements PageableResponse {
        INSTANCE;

        @JsonValue
        public String value() {
            return "INSTANCE";
        }
    }
}
