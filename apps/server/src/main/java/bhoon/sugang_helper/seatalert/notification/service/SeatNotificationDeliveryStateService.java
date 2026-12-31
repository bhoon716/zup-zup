package bhoon.sugang_helper.seatalert.notification.service;

import bhoon.sugang_helper.identity.api.notifications.NotificationDevice;
import bhoon.sugang_helper.identity.api.notifications.NotificationRecipient;
import bhoon.sugang_helper.identity.api.notifications.NotificationRecipients;
import bhoon.sugang_helper.identity.events.UserWithdrawnEvent;
import bhoon.sugang_helper.identity.events.WebPushDeviceRemovedEvent;
import bhoon.sugang_helper.identity.events.WebPushDisabledEvent;
import bhoon.sugang_helper.seatalert.api.NotificationChannel;
import bhoon.sugang_helper.seatalert.notification.dto.result.SeatNotificationDeliveryClaim;
import bhoon.sugang_helper.seatalert.notification.dto.result.SeatNotificationDeliveryDispatch;
import bhoon.sugang_helper.seatalert.notification.dto.result.SeatNotificationDeliveryFailureResult;
import bhoon.sugang_helper.seatalert.notification.entity.NotificationHistory;
import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationDelivery;
import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationOutbox;
import bhoon.sugang_helper.seatalert.notification.enums.SeatNotificationDeliveryStatus;
import bhoon.sugang_helper.seatalert.notification.repository.NotificationHistoryRepository;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationDeliveryRepository;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationOutboxRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.hibernate.Hibernate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SeatNotificationDeliveryStateService {

    private final SeatNotificationDeliveryRepository deliveryRepository;
    private final SeatNotificationOutboxRepository outboxRepository;
    private final MeterRegistry meterRegistry;
    private final NotificationHistoryRepository histories;
    private final NotificationRecipients recipients;
    private final InboxWebPushNotices notices;

    @Value("${app.notification.outbox.batch-size:50}")
    private int batchSize;

    @Value("${app.notification.outbox.lease-seconds:60}")
    private long leaseSeconds;

    @Transactional
    public List<SeatNotificationDeliveryClaim> claimReadyDeliveries() {
        return claimReadyDeliveries(batchSize);
    }

    @Transactional
    public List<SeatNotificationDeliveryClaim> claimReadyDeliveries(int limit) {
        LocalDateTime now = LocalDateTime.now();
        List<Long> readyIds = deliveryRepository.findReadyIds(
                SeatNotificationDeliveryStatus.PENDING,
                SeatNotificationDeliveryStatus.PROCESSING,
                now,
                PageRequest.of(0, Math.max(1, limit)));
        Map<Long, SeatNotificationDeliveryClaim> claimsById = new HashMap<>();
        for (Long id : readyIds.stream().sorted().toList()) {
            deliveryRepository.findByIdForUpdate(id)
                    .filter(delivery -> delivery.isReady(now))
                    .ifPresent(delivery -> claimsById.put(id, claimDelivery(delivery, LocalDateTime.now())));
        }
        return readyIds.stream().map(claimsById::get).filter(Objects::nonNull).toList();
    }

    @Transactional
    public SeatNotificationDeliveryDispatch startAttempt(SeatNotificationDeliveryClaim claim) {
        return deliveryRepository.findByIdForUpdate(claim.deliveryId())
                .filter(delivery -> delivery.canStartAttempt(claim.claimToken(), LocalDateTime.now()))
                .map(delivery -> {
                    delivery.startAttempt();
                    Hibernate.initialize(delivery.getOutbox());
                    return SeatNotificationDeliveryDispatch.from(delivery);
                })
                .orElse(null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void cancelDeliveries(Long userId, List<String> courseKeys) {
        LocalDateTime now = LocalDateTime.now();
        deliveryRepository.findCancellableIds(userId, courseKeys, SeatNotificationDeliveryStatus.ACTIVE_STATUSES)
                .stream()
                .flatMap(id -> deliveryRepository.findByIdForUpdate(id).stream())
                .filter(delivery -> SeatNotificationDeliveryStatus.ACTIVE_STATUSES.contains(delivery.getStatus()))
                .map(delivery -> {
                    delivery.cancel(now);
                    return delivery.getOutbox().getId();
                })
                .distinct()
                .sorted()
                .toList()
                .forEach(this::updateOutboxTerminalStatus);
    }

    @EventListener
    @Transactional
    public void onWebPushDeviceRemoved(WebPushDeviceRemovedEvent event) {
        List<SeatNotificationDelivery> active = deliveryRepository.findByUserIdAndChannelAndDeviceIdAndStatusInOrderById(
                event.userId(), NotificationChannel.WEB, event.deviceId(), SeatNotificationDeliveryStatus.ACTIVE_STATUSES);
        for (SeatNotificationDelivery delivery : active) {
            if (delivery.isAttemptStarted()) {
                delivery.cancel(LocalDateTime.now());
            } else {
                deliveryRepository.delete(delivery);
            }
        }
        active.stream().map(delivery -> delivery.getOutbox().getId()).distinct().sorted()
                .forEach(this::updateOutboxTerminalStatus);
    }

    @EventListener
    @Transactional
    public void onUserWithdrawn(UserWithdrawnEvent event) {
        cancelWebDeliveries(event.userId());
    }

    @EventListener
    @Transactional
    public void onWebPushDisabled(WebPushDisabledEvent event) {
        cancelWebDeliveries(event.userId());
    }

    private void cancelWebDeliveries(Long userId) {
        List<SeatNotificationDelivery> active = activeWebDeliveries(userId);
        LocalDateTime now = LocalDateTime.now();
        active.forEach(delivery -> delivery.cancel(now));
        active.stream().map(delivery -> delivery.getOutbox().getId()).distinct().sorted()
                .forEach(this::updateOutboxTerminalStatus);
    }

    private List<SeatNotificationDelivery> activeWebDeliveries(Long userId) {
        return deliveryRepository.findByUserIdAndChannelAndStatusInOrderById(
                userId, NotificationChannel.WEB, SeatNotificationDeliveryStatus.ACTIVE_STATUSES);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SeatNotificationDeliveryFailureResult settleAttempt(SeatNotificationDeliveryClaim claim, Long userId,
                                                                SeatDeliveryAttempt attempt, String failureCode,
                                                                int maximumAttempts) {
        Optional<NotificationRecipient> active = attempt.failures().isEmpty()
                ? Optional.empty() : recipients.findActiveByIdForUpdate(userId);
        Optional<SeatNotificationDelivery> claimedDelivery = findClaimedForSettlement(claim);
        if (claimedDelivery.isEmpty()) {
            return SeatNotificationDeliveryFailureResult.stale();
        }
        SeatNotificationDelivery delivery = claimedDelivery.get();
        boolean cancelled = delivery.getStatus() == SeatNotificationDeliveryStatus.CANCELLED;
        boolean unavailable = attempt.missingWebTarget() || isExpiredDevice(delivery, attempt);
        boolean deadLettered = false;
        if (cancelled) {
            delivery.settleCancelledAttempt(claim.claimToken(), failureCode);
        } else if (unavailable) {
            delivery.skipAttempt(LocalDateTime.now());
        } else {
            deadLettered = settleDelivery(delivery, attempt, failureCode, maximumAttempts);
        }
        if (attempt.sent()) {
            saveHistory(delivery, attempt);
        }
        if (active.isPresent()) {
            recordNotices(delivery, attempt, active.get(), deadLettered);
        }
        if (!cancelled) {
            updateOutboxTerminalStatus(delivery.getOutbox().getId());
        }
        return new SeatNotificationDeliveryFailureResult(true, deadLettered, delivery.getAttempts(), cancelled);
    }

    private boolean settleDelivery(SeatNotificationDelivery delivery, SeatDeliveryAttempt attempt,
                                   String failureCode, int maximumAttempts) {
        if (attempt.sent()) {
            delivery.markSent();
            return false;
        }
        LocalDateTime now = LocalDateTime.now();
        if (attempt.channelFailure() == null) {
            delivery.skipAttempt(now);
            return false;
        }
        return delivery.markFailure(failureCode, maximumAttempts, now,
                NotificationDeliveryRetry.retryAt(now, attempt.channelFailure()));
    }

    private boolean isExpiredDevice(SeatNotificationDelivery delivery, SeatDeliveryAttempt attempt) {
        return delivery.getChannel() == NotificationChannel.WEB
                && InboxWebPushNotices.isInvalidSubscription(attempt.channelFailure());
    }

    private void saveHistory(SeatNotificationDelivery delivery, SeatDeliveryAttempt attempt) {
        histories.save(NotificationHistory.builder()
                .userId(delivery.getUserId())
                .courseKey(delivery.getOutbox().getCourseKey())
                .title(attempt.title())
                .message(attempt.body())
                .channel(delivery.getChannel())
                .build());
    }

    private void recordNotices(SeatNotificationDelivery delivery, SeatDeliveryAttempt attempt,
                               NotificationRecipient user, boolean deadLettered) {
        SeatNotificationOutbox outbox = delivery.getOutbox();
        NotificationChannel channel = delivery.getChannel();
        for (SeatDeliveryAttempt.TargetFailure failure : attempt.failures()) {
            NotificationDevice device = failure.target().getDevice();
            String sourceKey = "seat:" + delivery.getId() + (device == null ? "" : ":" + device.id());
            notices.recordFailure(user, sourceKey, outbox.getCourseKey(), outbox.getCourseName(),
                    channel, failure.target(), failure.exception(), deadLettered);
        }
    }

    private SeatNotificationDeliveryClaim claimDelivery(SeatNotificationDelivery delivery, LocalDateTime now) {
        String claimToken = delivery.claim(now.plusSeconds(leaseSeconds));
        recordClaimLag(delivery, now);
        return new SeatNotificationDeliveryClaim(delivery.getId(), claimToken, now, delivery.getChannel());
    }

    private Optional<SeatNotificationDelivery> findClaimedForSettlement(SeatNotificationDeliveryClaim claim) {
        return deliveryRepository.findByIdForUpdate(claim.deliveryId())
                .filter(delivery -> delivery.acceptAttemptResult(claim.claimToken()));
    }

    private void updateOutboxTerminalStatus(Long outboxId) {
        SeatNotificationOutbox lockedOutbox = outboxRepository.findByIdForUpdate(outboxId)
                .orElseThrow(() -> new IllegalStateException("알림 발송 대기 항목을 찾을 수 없습니다. ID: " + outboxId));
        List<SeatNotificationDeliveryStatus> statuses = deliveryRepository.findStatusesByOutboxId(outboxId);
        if (SeatNotificationDeliveryStatus.ACTIVE_STATUSES.stream().anyMatch(statuses::contains)) {
            return;
        }
        if (statuses.contains(SeatNotificationDeliveryStatus.DLQ)) {
            lockedOutbox.markDeadLettered();
            return;
        }
        lockedOutbox.markCompleted();
    }

    private void recordClaimLag(SeatNotificationDelivery delivery, LocalDateTime claimedAt) {
        if (delivery.getCreatedAt() == null) {
            return;
        }
        Timer timer = meterRegistry.timer(
                "notification.outbox.claim.lag", "channel", delivery.getChannel().name());
        if (timer != null) {
            timer.record(Duration.between(delivery.getCreatedAt(), claimedAt));
        }
    }

}
