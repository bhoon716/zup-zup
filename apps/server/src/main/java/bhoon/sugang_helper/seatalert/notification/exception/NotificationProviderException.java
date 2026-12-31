package bhoon.sugang_helper.seatalert.notification.exception;

import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import lombok.Getter;

@Getter
public class NotificationProviderException extends CustomException {

    private final boolean retryable;
    private final String reason;
    private final Integer statusCode;
    private final Long retryAfterSeconds;

    public NotificationProviderException(ErrorCode errorCode, boolean retryable, String reason,
                                        Integer statusCode, Throwable cause) {
        this(errorCode, retryable, reason, statusCode, null, cause);
    }

    public NotificationProviderException(ErrorCode errorCode, boolean retryable, String reason,
                                         Integer statusCode, Long retryAfterSeconds, Throwable cause) {
        super(errorCode);
        this.retryable = retryable;
        this.reason = reason;
        this.statusCode = statusCode;
        this.retryAfterSeconds = retryAfterSeconds;
        if (cause != null) {
            initCause(cause);
        }
    }
}
