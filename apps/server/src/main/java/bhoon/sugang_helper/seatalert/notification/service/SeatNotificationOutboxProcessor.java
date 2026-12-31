package bhoon.sugang_helper.seatalert.notification.service;

import bhoon.sugang_helper.common.api.security.SensitiveDataRedactor;
import bhoon.sugang_helper.identity.api.notifications.NotificationDevice;
import bhoon.sugang_helper.identity.api.notifications.NotificationRecipient;
import bhoon.sugang_helper.identity.api.notifications.NotificationRecipients;
import bhoon.sugang_helper.seatalert.api.NotificationChannel;
import bhoon.sugang_helper.seatalert.notification.dto.result.SeatNotificationDeliveryClaim;
import bhoon.sugang_helper.seatalert.notification.dto.result.SeatNotificationDeliveryDispatch;
import bhoon.sugang_helper.seatalert.notification.dto.result.SeatNotificationDeliveryFailureResult;
import bhoon.sugang_helper.seatalert.notification.entity.SeatInboxItem;
import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationDelivery;
import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationOutbox;
import bhoon.sugang_helper.seatalert.notification.enums.SeatNotificationDeliveryStatus;
import bhoon.sugang_helper.seatalert.notification.enums.SeatNotificationOutboxStatus;
import bhoon.sugang_helper.seatalert.notification.repository.SeatInboxRepository;
import bhoon.sugang_helper.seatalert.notification.repository.SeatInboxRepository.InboxRecipient;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationDeliveryRepository;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationDeliveryRepository.DeliveryRecipient;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationOutboxRepository;
import bhoon.sugang_helper.seatalert.subscription.service.SubscriptionQueryService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class SeatNotificationOutboxProcessor {

    private static final String EXCEPTION_TYPE_KEY = "exceptionType";
    private static final String FAILURE_CODE_KEY = "failureCode";

    private static final String EVENT_KEY = "event";
    private static final String DELIVERY_ID_KEY = "deliveryId";

    private static final String CHANNEL_TAG = "channel";
    private static final int RECIPIENT_LOOKUP_BATCH_SIZE = 1_000;

    private final SeatNotificationOutboxRepository outboxRepository;
    private final SeatNotificationDeliveryRepository deliveryRepository;
    private final SeatInboxRepository inboxRepository;
    private final SubscriptionQueryService subscriptionQueryService;
    private final NotificationRecipients userNotificationQuery;
    private final NotificationChannelPolicy notificationChannelPolicy;
    private final NotificationService notificationService;
    private final SeatNotificationDeliveryStateService deliveryStateService;
    private final MeterRegistry meterRegistry;

    @Value("${app.notification.outbox.batch-size:50}")
    private int batchSize;

    @Value("${app.notification.outbox.max-attempts:10}")
    private int maximumAttempts;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void materializePendingOutboxes() {
        List<Long> outboxIds = outboxRepository.findIdsByStatus(
                SeatNotificationOutboxStatus.PENDING, PageRequest.of(0, batchSize));
        if (outboxIds.isEmpty()) {
            return;
        }

        Map<Long, List<Long>> candidates = subscriptionQueryService.findActiveRecipientIdsByOutboxId(outboxIds);
        RecipientData recipients = loadRecipientData(candidates.values().stream()
                .flatMap(List::stream).distinct().sorted().toList());
        List<SeatNotificationOutbox> outboxes = outboxRepository.findByIdsAndStatusForUpdate(
                outboxIds, SeatNotificationOutboxStatus.PENDING);
        if (outboxes.isEmpty()) {
            return;
        }

        Map<Long, List<Long>> userIdsByOutbox = recipients.usersById().isEmpty() ? Map.of()
                : subscriptionQueryService.findActiveRecipientIdsByOutboxId(
                        outboxes.stream().map(SeatNotificationOutbox::getId).toList());
        if (userIdsByOutbox.isEmpty()) {
            outboxes.forEach(SeatNotificationOutbox::markCompleted);
            return;
        }

        List<Long> outboxesWithRecipients = List.copyOf(userIdsByOutbox.keySet());
        Map<Long, Set<Long>> existingInboxUsersByOutbox = inboxRepository.findExistingRecipients(outboxesWithRecipients)
                .stream()
                .collect(Collectors.groupingBy(InboxRecipient::getOutboxId,
                        Collectors.mapping(InboxRecipient::getUserId, Collectors.toSet())));
        Map<Long, List<DeliveryRecipient>> existingDeliveriesByOutbox = deliveryRepository
                .findExistingRecipientsByOutboxIds(outboxesWithRecipients, List.of(NotificationChannel.values())).stream()
                .collect(Collectors.groupingBy(DeliveryRecipient::getOutboxId));

        for (SeatNotificationOutbox outbox : outboxes) {
            Long outboxId = outbox.getId();
            materializeOutbox(outbox, userIdsByOutbox.getOrDefault(outboxId, List.of()), recipients,
                    existingInboxUsersByOutbox.getOrDefault(outboxId, Set.of()),
                    existingDeliveriesByOutbox.getOrDefault(outboxId, List.of()));
        }
    }

    public void processDelivery(SeatNotificationDeliveryClaim claim) {
        SeatNotificationDeliveryDispatch dispatch = deliveryStateService.startAttempt(claim);
        if (dispatch == null) {
            return;
        }

        recordClaimToAttemptLag(claim, dispatch.channel());
        SeatDeliveryAttempt attempt = notificationService.attemptSeatOpening(
                dispatch.userId(), dispatch.channel(), dispatch.outbox(), dispatch.idempotencyKey(), dispatch.deviceId());
        RuntimeException failure = attempt.channelFailure();
        String failureCode = failure == null ? null : SensitiveDataRedactor.failureCode(failure);
        int attempts = failure != null && NotificationFailureClassifier.isRetryable(failure) ? maximumAttempts : 1;
        SeatNotificationDeliveryFailureResult result = NotificationDeliveryRetry.settle(
                () -> deliveryStateService.settleAttempt(claim, dispatch.userId(), attempt, failureCode, attempts));
        if (dispatch.channel() == NotificationChannel.WEB && InboxWebPushNotices.isInvalidSubscription(failure)) {
            return;
        }
        if (failure == null) {
            if (!result.settled()) {
                logSuccessSettlementSkipped(claim.deliveryId());
            }
            return;
        }
        reportDeliveryFailure(claim, dispatch, failure, failureCode, result);
    }

    private void reportDeliveryFailure(SeatNotificationDeliveryClaim claim, SeatNotificationDeliveryDispatch dispatch,
                                       RuntimeException failure, String failureCode,
                                       SeatNotificationDeliveryFailureResult result) {
        if (!result.settled()) {
            logFailureSettlementSkipped(claim.deliveryId());
            return;
        }
        if (result.deadLettered()) {
            meterRegistry.counter("notification.outbox.dlq", CHANNEL_TAG, dispatch.channel().name()).increment();
            logDeadLetteredDelivery(claim, dispatch, failureCode, failure);
            return;
        }
        if (!result.cancelled()) {
            meterRegistry.counter("notification.outbox.retry", CHANNEL_TAG, dispatch.channel().name()).increment();
            logRetryScheduled(claim, dispatch, result.attempts(), failureCode, failure);
        }
    }

    private void logDeadLetteredDelivery(SeatNotificationDeliveryClaim claim, SeatNotificationDeliveryDispatch dispatch,
                                         String failureCode, RuntimeException e) {
        log.atError().addKeyValue(EVENT_KEY, "notification_delivery_dead_lettered")
                .addKeyValue(DELIVERY_ID_KEY, claim.deliveryId())
                .addKeyValue("outboxId", dispatch.outbox().getId())
                .addKeyValue(CHANNEL_TAG, dispatch.channel())
                .addKeyValue(FAILURE_CODE_KEY, failureCode)
                .addKeyValue(EXCEPTION_TYPE_KEY, SensitiveDataRedactor.exceptionType(e))
                .setCause(SensitiveDataRedactor.safeStackTrace(e))
                .log("[Notification Outbox] 발송 재시도 종료 후 DLQ 이동.");
    }

    private void logRetryScheduled(SeatNotificationDeliveryClaim claim, SeatNotificationDeliveryDispatch dispatch,
                                   int attempts, String failureCode, RuntimeException e) {
        log.atWarn().addKeyValue(EVENT_KEY, "notification_delivery_retry_scheduled")
                .addKeyValue(DELIVERY_ID_KEY, claim.deliveryId())
                .addKeyValue("attempts", attempts)
                .addKeyValue(CHANNEL_TAG, dispatch.channel())
                .addKeyValue(FAILURE_CODE_KEY, failureCode)
                .addKeyValue(EXCEPTION_TYPE_KEY, SensitiveDataRedactor.exceptionType(e))
                .log("[Notification Outbox] 발송 재시도 예약.");
    }

    private void recordClaimToAttemptLag(SeatNotificationDeliveryClaim claim, NotificationChannel channel) {
        Timer timer = meterRegistry.timer(
                "notification.outbox.claim_to_attempt", CHANNEL_TAG, channel.name());
        if (timer != null) {
            timer.record(Duration.between(claim.claimedAt(), LocalDateTime.now()));
        }
    }

    private void materializeOutbox(SeatNotificationOutbox outbox, List<Long> userIds, RecipientData recipients,
                                   Set<Long> existingInboxUsers, List<DeliveryRecipient> existingDeliveries) {
        if (userIds.isEmpty()) {
            outbox.markCompleted();
            return;
        }

        List<NotificationRecipient> activeRecipients = userIds.stream()
                .filter(recipients.usersById()::containsKey)
                .map(recipients.usersById()::get)
                .toList();
        inboxRepository.saveAll(activeRecipients.stream()
                .filter(user -> !existingInboxUsers.contains(user.id()))
                .map(user -> SeatInboxItem.from(outbox, user.id()))
                .toList());

        List<SeatNotificationDelivery> deliveriesToSave =
                buildMissingDeliveries(outbox, activeRecipients, recipients.devicesByUser(), existingDeliveries);
        if (!deliveriesToSave.isEmpty()) {
            deliveryRepository.saveAll(deliveriesToSave);
            outbox.markProcessing();
            return;
        }
        if (existingDeliveries.stream().map(DeliveryRecipient::getStatus)
                .anyMatch(SeatNotificationDeliveryStatus.ACTIVE_STATUSES::contains)) {
            outbox.markProcessing();
            return;
        }
        outbox.markCompleted();
    }

    private RecipientData loadRecipientData(List<Long> userIds) {
        Map<Long, NotificationRecipient> usersById = new HashMap<>();
        Map<Long, List<NotificationDevice>> devicesByUser = new HashMap<>();
        for (int start = 0; start < userIds.size(); start += RECIPIENT_LOOKUP_BATCH_SIZE) {
            List<Long> batch = userIds.subList(start, Math.min(start + RECIPIENT_LOOKUP_BATCH_SIZE, userIds.size()));
            for (NotificationRecipient user : userNotificationQuery.findActiveByIdsForShare(batch)) {
                usersById.put(user.id(), user);
            }
            for (NotificationDevice device : userNotificationQuery.findDevicesByUserIds(batch)) {
                devicesByUser.computeIfAbsent(device.userId(), id -> new ArrayList<>()).add(device);
            }
        }
        return new RecipientData(usersById, devicesByUser);
    }

    private List<SeatNotificationDelivery> buildMissingDeliveries(
            SeatNotificationOutbox outbox, List<NotificationRecipient> activeRecipients,
            Map<Long, List<NotificationDevice>> devicesByUser, List<DeliveryRecipient> existingDeliveries) {
        Map<Long, Set<NotificationChannel>> existingChannelsByUser = existingDeliveries.stream()
                .collect(Collectors.groupingBy(DeliveryRecipient::getUserId,
                        Collectors.mapping(DeliveryRecipient::getChannel, Collectors.toSet())));

        List<SeatNotificationDelivery> deliveriesToSave = new ArrayList<>();
        for (NotificationRecipient user : activeRecipients) {
            Set<NotificationChannel> existingChannels = existingChannelsByUser.getOrDefault(user.id(), Set.of());
            addRecipientDeliveries(outbox, user, devicesByUser.get(user.id()), existingChannels, deliveriesToSave);
        }
        return deliveriesToSave;
    }

    private record RecipientData(Map<Long, NotificationRecipient> usersById,
                                 Map<Long, List<NotificationDevice>> devicesByUser) {
    }

    private void addRecipientDeliveries(SeatNotificationOutbox outbox, NotificationRecipient user,
                                        List<NotificationDevice> devices,
                                        Set<NotificationChannel> existingChannels,
                                        List<SeatNotificationDelivery> deliveries) {
        for (NotificationChannel channel : NotificationChannel.values()) {
            if (!notificationChannelPolicy.isChannelEnabled(user, channel) || existingChannels.contains(channel)) {
                continue;
            }
            var targets = notificationChannelPolicy.resolveDeliveryTargets(user, devices, channel);
            for (var target : targets) {
                NotificationDevice device = target.getDevice();
                if (device != null && device.registeredAt() != null && outbox.getCreatedAt() != null
                        && device.registeredAt().isAfter(outbox.getCreatedAt())) {
                    continue;
                }
                long deviceId = device == null ? SeatNotificationDelivery.NO_DEVICE : device.id();
                deliveries.add(SeatNotificationDelivery.builder()
                        .outbox(outbox).userId(user.id()).channel(channel).deviceId(deviceId).build());
            }
        }
    }

    private void logSuccessSettlementSkipped(Long deliveryId) {
        log.atInfo().addKeyValue(EVENT_KEY, "notification_success_settlement_skipped")
                .addKeyValue(DELIVERY_ID_KEY, deliveryId)
                .log("[Notification Outbox] 선점이 바뀐 작업의 성공 정산 생략.");
    }

    private void logFailureSettlementSkipped(Long deliveryId) {
        log.atInfo().addKeyValue(EVENT_KEY, "notification_failure_settlement_skipped")
                .addKeyValue(DELIVERY_ID_KEY, deliveryId)
                .log("[Notification Outbox] 선점이 바뀐 작업의 실패 정산 생략.");
    }

}
