package bhoon.sugang_helper.common.api.response;

import org.springframework.data.domain.Sort;

public record SortResponse(boolean empty, boolean sorted, boolean unsorted) {

    static SortResponse from(Sort sort) {
        return new SortResponse(sort.isEmpty(), sort.isSorted(), sort.isUnsorted());
    }
}
