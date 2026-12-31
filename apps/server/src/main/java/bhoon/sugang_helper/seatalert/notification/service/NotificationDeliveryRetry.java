package bhoon.sugang_helper.seatalert.notification.service;

import bhoon.sugang_helper.seatalert.notification.exception.NotificationProviderException;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;

final class NotificationDeliveryRetry {

    private static final int MAX_SETTLEMENT_ATTEMPTS = 3;
    private static final long RETRY_INTERVAL_SECONDS = 60;
    private static final LocalDateTime LAST_DATABASE_TIME = LocalDateTime.of(9999, 12, 31, 23, 59, 59);

    private NotificationDeliveryRetry() {
    }

    static LocalDateTime retryAt(LocalDateTime now, RuntimeException failure) {
        long seconds = RETRY_INTERVAL_SECONDS;
        if (failure instanceof NotificationProviderException provider && provider.getRetryAfterSeconds() != null) {
            seconds = Math.max(seconds, provider.getRetryAfterSeconds());
        }
        return now.plusSeconds(Math.min(seconds, ChronoUnit.SECONDS.between(now, LAST_DATABASE_TIME)));
    }

    static <T> T settle(Supplier<T> operation) {
        for (int attempt = 1; ; attempt++) {
            try {
                return operation.get();
            } catch (DataAccessException | TransactionException exception) {
                if (attempt >= MAX_SETTLEMENT_ATTEMPTS) {
                    throw exception;
                }
            }
        }
    }
}
