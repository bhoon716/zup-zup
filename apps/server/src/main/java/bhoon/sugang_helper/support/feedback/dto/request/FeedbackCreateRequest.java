package bhoon.sugang_helper.support.feedback.dto.request;

import bhoon.sugang_helper.support.feedback.enums.FeedbackType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record FeedbackCreateRequest(
        @NotNull(message = "분류를 선택해주세요.") FeedbackType type,

        @NotBlank(message = "제목을 입력해주세요.")
        @Size(max = 100, message = "제목은 100자 이하로 입력해주세요.") String title,

        @NotBlank(message = "내용을 입력해주세요.") String content, String metaInfo) {
}
