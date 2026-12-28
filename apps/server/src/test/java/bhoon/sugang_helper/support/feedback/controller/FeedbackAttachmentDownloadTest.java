package bhoon.sugang_helper.support.feedback.controller;

import static org.assertj.core.api.Assertions.assertThat;

import bhoon.sugang_helper.common.api.storage.LoadedFile;
import bhoon.sugang_helper.support.feedback.dto.result.FeedbackAttachmentDownload;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;

class FeedbackAttachmentDownloadTest {

    @Test
    @DisplayName("문의 첨부파일 다운로드는 한글 파일명과 저장된 파일 형식을 유지한다")
    void preservesOriginalNameAndContentType() {
        LoadedFile file = new LoadedFile(new ByteArrayResource(new byte[]{1}), MediaType.IMAGE_PNG);
        String name = "강의 시간표.png";

        var response = FeedbackAttachmentDownload.from(file, name).toResponse();

        assertThat(response.getHeaders().getContentDisposition().isAttachment()).isTrue();
        assertThat(response.getHeaders().getContentDisposition().getFilename()).isEqualTo(name);
        assertThat(response.getHeaders().getContentType()).isEqualTo(file.contentType());
        assertThat(response.getBody()).isSameAs(file.resource());
    }
}
