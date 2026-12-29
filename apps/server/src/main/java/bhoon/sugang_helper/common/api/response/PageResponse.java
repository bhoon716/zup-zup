package bhoon.sugang_helper.common.api.response;

import java.util.List;
import org.springframework.data.domain.Page;

public record PageResponse<T>(List<T> content, PageableResponse pageable, int totalPages, long totalElements,
                              boolean last, int size, int number, SortResponse sort, int numberOfElements,
                              boolean first, boolean empty) {

    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(page.getContent(), PageableResponse.from(page.getPageable()),
                page.getTotalPages(), page.getTotalElements(), page.isLast(), page.getSize(),
                page.getNumber(), SortResponse.from(page.getSort()), page.getNumberOfElements(),
                page.isFirst(), page.isEmpty());
    }
}
