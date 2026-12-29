package bhoon.sugang_helper.campus.schedule.dto.response;

import static org.assertj.core.api.Assertions.assertThat;

import bhoon.sugang_helper.campus.schedule.entity.Schedule;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ScheduleResponseTest {

    @Test
    @DisplayName("일정 응답은 대시보드와 동일하게 dDay만 직렬화하고 대표 일정 여부는 별도로 반환한다")
    void serializesSingleDdayLabel() {
        LocalDate today = LocalDate.of(2027, 2, 1);
        Schedule schedule = Schedule.builder()
                .scheduleType("수강신청")
                .startDate(today)
                .endDate(today)
                .ddayEnabled(true)
                .build();
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

        JsonNode json = mapper.valueToTree(ScheduleResponse.from(schedule, today));

        assertThat(json.path("dDay").asText()).isEqualTo("D-Day");
        assertThat(json.has("dday")).isFalse();
        assertThat(json.path("ddayEnabled").asBoolean()).isTrue();
    }
}
