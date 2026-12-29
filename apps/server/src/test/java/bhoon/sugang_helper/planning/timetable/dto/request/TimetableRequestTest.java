package bhoon.sugang_helper.planning.timetable.dto.request;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TimetableRequestTest {

    @ParameterizedTest
    @ValueSource(strings = {"isPrimary", "primary"})
    @DisplayName("시간표 생성 요청은 두 필드명 모두 대표 시간표 지정으로 읽는다")
    void readsPrimaryFlag(String field) throws Exception {
        String body = """
                {"name":"새 시간표","%s":true}
                """.formatted(field);

        TimetableRequest request = new ObjectMapper().readValue(body, TimetableRequest.class);

        assertThat(request.isPrimary()).isTrue();
    }
}
