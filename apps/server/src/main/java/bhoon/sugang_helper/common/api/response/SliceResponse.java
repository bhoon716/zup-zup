package bhoon.sugang_helper.common.api.response;

import java.util.List;
import org.springframework.data.domain.Slice;

public record SliceResponse<T>(List<T> content, PageableResponse pageable, boolean last, int size,
                               int number, SortResponse sort, int numberOfElements, boolean first, boolean empty) {

    public static <T> SliceResponse<T> from(Slice<T> slice) {
        return new SliceResponse<>(slice.getContent(), PageableResponse.from(slice.getPageable()),
                slice.isLast(), slice.getSize(), slice.getNumber(), SortResponse.from(slice.getSort()),
                slice.getNumberOfElements(), slice.isFirst(), slice.isEmpty());
    }
}
