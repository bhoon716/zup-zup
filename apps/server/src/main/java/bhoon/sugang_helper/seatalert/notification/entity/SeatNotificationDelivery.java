package bhoon.sugang_helper.seatalert.notification.entity;

import bhoon.sugang_helper.common.api.persistence.BaseTimeEntity;
import bhoon.sugang_helper.seatalert.api.NotificationChannel;
import bhoon.sugang_helper.seatalert.notification.enums.SeatNotificationDeliveryStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "seat_notification_deliveries", uniqueConstraints = {
        @UniqueConstraint(name = "uk_seat_delivery_outbox_user_channel_device",
                columnNames = {"outbox_id", "user_id", "channel", "device_id"})
})
public class SeatNotificationDelivery extends BaseTimeEntity {

    public static final long NO_DEVICE = 0L;

    private static final Pattern FAILURE_CODE_PATTERN = Pattern.compile("^(?:[A-Z]\\d{3}|UNEXPECTED)$");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "outbox_id", nullable = false)
    private SeatNotificationOutbox outbox;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "device_id", nullable = false)
    private long deviceId;

    @Column(name = "idempotency_key", nullable = false, length = 36, updatable = false)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private NotificationChannel channel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SeatNotificationDeliveryStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private LocalDateTime nextAttemptAt;

    @Column(name = "locked_until")
    private LocalDateTime lockedUntil;

    @Column(name = "claim_token", length = 36)
    private String claimToken;

    @Column(name = "attempt_started", nullable = false)
    private boolean attemptStarted;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "superseded_attempt_tokens", nullable = false)
    private Set<String> supersededAttemptTokens = new HashSet<>();

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "dead_lettered_at")
    private LocalDateTime deadLetteredAt;

    @Version
    @Column(nullable = false)
    private Long version;

    @Builder
    private SeatNotificationDelivery(SeatNotificationOutbox outbox, Long userId, NotificationChannel channel, long deviceId) {
        this.outbox = outbox;
        this.userId = userId;
        this.channel = channel;
        this.deviceId = deviceId;
        this.idempotencyKey = UUID.randomUUID().toString();
        this.status = SeatNotificationDeliveryStatus.PENDING;
        this.nextAttemptAt = LocalDateTime.now();
    }

    public void skipAttempt(LocalDateTime now) {
        clearClaim();
        cancel(now);
    }

    public boolean isReady(LocalDateTime now) {
        return switch (this.status) {
            case PENDING -> !this.nextAttemptAt.isAfter(now);
            case PROCESSING -> this.lockedUntil != null && this.lockedUntil.isBefore(now);
            default -> false;
        };
    }

    public String claim(LocalDateTime until) {
        if (this.attemptStarted) {
            this.supersededAttemptTokens.add(this.claimToken);
        }
        this.status = SeatNotificationDeliveryStatus.PROCESSING;
        this.lockedUntil = until;
        this.claimToken = UUID.randomUUID().toString();
        this.attemptStarted = false;
        return this.claimToken;
    }

    public boolean canStartAttempt(String token, LocalDateTime now) {
        return this.status == SeatNotificationDeliveryStatus.PROCESSING && ownsClaim(token)
                && !this.attemptStarted && this.lockedUntil.isAfter(now);
    }

    public void startAttempt() {
        this.attemptStarted = true;
    }

    public boolean acceptAttemptResult(String token) {
        if (this.attemptStarted && ownsClaim(token)) {
            return true;
        }
        return this.supersededAttemptTokens.remove(token) && this.status == SeatNotificationDeliveryStatus.CANCELLED;
    }

    public void cancel(LocalDateTime now) {
        this.status = SeatNotificationDeliveryStatus.CANCELLED;
        this.cancelledAt = now;
        if (!this.attemptStarted) {
            clearClaim();
        }
    }

    @SuppressWarnings("PMD.NullAssignment")
    public void settleCancelledAttempt(String token, String failureCode) {
        if (failureCode == null) {
            this.lastError = null;
        } else {
            recordFailure(failureCode);
        }
        if (ownsClaim(token)) {
            clearClaim();
        }
    }

    @SuppressWarnings("PMD.NullAssignment")
    private void clearClaim() {
        this.lockedUntil = null;
        this.claimToken = null;
        this.attemptStarted = false;
    }

    @SuppressWarnings("PMD.NullAssignment")
    public void markSent() {
        this.status = SeatNotificationDeliveryStatus.SENT;
        this.supersededAttemptTokens.clear();
        clearClaim();
        this.lastError = null;
    }

    public boolean markFailure(String failureCode, int maximumAttempts, LocalDateTime failedAt,
                               LocalDateTime retryAt) {
        recordFailure(failureCode);
        clearClaim();
        if (this.attempts >= maximumAttempts) {
            this.status = SeatNotificationDeliveryStatus.DLQ;
            this.supersededAttemptTokens.clear();
            this.deadLetteredAt = failedAt;
            return true;
        }
        this.status = SeatNotificationDeliveryStatus.PENDING;
        this.nextAttemptAt = retryAt;
        return false;
    }

    private void recordFailure(String failureCode) {
        this.attempts++;
        this.lastError = failureCode != null && FAILURE_CODE_PATTERN.matcher(failureCode).matches()
                ? failureCode
                : "UNEXPECTED";
    }

    @SuppressWarnings("PMD.NullAssignment")
    public void replay(LocalDateTime now) {
        this.status = SeatNotificationDeliveryStatus.PENDING;
        this.attempts = 0;
        this.supersededAttemptTokens.clear();
        this.nextAttemptAt = now;
        clearClaim();
        this.lastError = null;
        this.deadLetteredAt = null;
    }

    private boolean ownsClaim(String token) {
        return token != null && Objects.equals(this.claimToken, token);
    }
}
