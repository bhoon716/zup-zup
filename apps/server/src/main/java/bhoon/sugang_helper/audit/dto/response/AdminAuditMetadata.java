package bhoon.sugang_helper.audit.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

public record AdminAuditMetadata(String schema, int version, String event, AdminAuditMetadata.Data data) {

    private static final String SCHEMA = "admin-action";
    private static final int VERSION = 1;

    public static AdminAuditMetadata statusChanged(String previousStatus, String newStatus) {
        return create("STATUS_CHANGED", new StatusChange(previousStatus, newStatus));
    }

    public static AdminAuditMetadata replyCreated(Long feedbackId, ContentSummary content) {
        return create("REPLY_CREATED", new ReplyChange(feedbackId, null, content));
    }

    public static AdminAuditMetadata replyUpdated(Long feedbackId, ContentSummary beforeContent,
                                                   ContentSummary afterContent) {
        return create("REPLY_UPDATED", new ReplyChange(feedbackId, beforeContent, afterContent));
    }

    public static AdminAuditMetadata replyDeleted(Long feedbackId, ContentSummary content) {
        return create("REPLY_DELETED", new ReplyChange(feedbackId, content, null));
    }

    public static AdminAuditMetadata attachmentAccessed(Long feedbackId) {
        return create("ATTACHMENT_ACCESSED", new AttachmentAccess(feedbackId));
    }

    public static AdminAuditMetadata deliveryReplayed(String previousStatus, int attemptsBefore) {
        return create("DELIVERY_REPLAYED", new DeliveryReplay(previousStatus, attemptsBefore, true));
    }

    @JsonProperty("supported")
    public boolean supported() {
        return true;
    }

    private static AdminAuditMetadata create(String event, Data data) {
        return new AdminAuditMetadata(SCHEMA, VERSION, event, data);
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public sealed interface Data {
    }

    private record StatusChange(String previousStatus, String newStatus) implements Data {
    }

    private record ReplyChange(Long feedbackId, ContentSummary beforeContent, ContentSummary afterContent)
            implements Data {
    }

    private record AttachmentAccess(Long feedbackId) implements Data {
    }

    private record DeliveryReplay(String previousStatus, int attemptsBefore, boolean idempotencyKeyRetained)
            implements Data {
    }
}
