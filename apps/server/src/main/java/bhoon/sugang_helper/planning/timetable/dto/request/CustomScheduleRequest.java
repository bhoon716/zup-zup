package bhoon.sugang_helper.planning.timetable.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class CustomScheduleRequest {

    @NotBlank(message = "일정 제목을 입력해주세요.")
    @Size(max = 100, message = "일정 제목은 100자 이내로 입력해주세요.")
    private String title;

    @Size(max = 50, message = "교수명은 50자 이내로 입력해주세요.")
    private String professor;

    @NotEmpty(message = "최소 하나 이상의 시간대를 선택해주세요.")
    @Valid
    private List<CustomScheduleTimeRequest> schedules;

    public CustomScheduleRequest(String title, String professor, List<CustomScheduleTimeRequest> schedules) {
        this.title = title;
        this.professor = professor;
        this.schedules = schedules;
    }
}
