package bhoon.sugang_helper.support.feedback.dto.result;

import bhoon.sugang_helper.common.api.storage.LoadedFile;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

public record FeedbackAttachmentDownload(Resource resource, String originalName, MediaType contentType) {

    public static FeedbackAttachmentDownload from(LoadedFile file, String originalName) {
        return new FeedbackAttachmentDownload(file.resource(), originalName, file.contentType());
    }

    public ResponseEntity<Resource> toResponse() {
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(originalName, StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(contentType)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(resource);
    }
}
