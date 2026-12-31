package bhoon.sugang_helper.seatalert.notification.client;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

final class RetryAfter {

    private RetryAfter() {
    }

    static Long parseSeconds(String header) {
        return parseSeconds(header, Instant.now());
    }

    static Long parseSeconds(String header, Instant now) {
        if (header == null || header.isBlank()) {
            return null;
        }
        String value = header.trim();
        try {
            if (value.matches("[0-9]+")) {
                return Long.valueOf(value);
            }
            long retryAt = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toEpochSecond();
            return Math.max(0L, retryAt - now.getEpochSecond());
        } catch (NumberFormatException exception) {
            return Long.MAX_VALUE;
        } catch (DateTimeParseException exception) {
            return null;
        }
    }
}
