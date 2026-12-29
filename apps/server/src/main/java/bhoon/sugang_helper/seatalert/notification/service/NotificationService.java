package bhoon.sugang_helper.seatalert.notification.service;

import bhoon.sugang_helper.seatalert.api.NotificationOperations;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.common.api.cache.RedisAccess;
import bhoon.sugang_helper.identity.api.notifications.NotificationDevice;
import bhoon.sugang_helper.identity.api.notifications.NotificationRecipient;
import bhoon.sugang_helper.identity.api.notifications.NotificationRecipients;
import bhoon.sugang_helper.seatalert.api.NotificationChannel;
import bhoon.sugang_helper.seatalert.notification.client.NotificationProviderResilience;
import bhoon.sugang_helper.seatalert.notification.client.NotificationSender;
import bhoon.sugang_helper.seatalert.notification.dto.provider.NotificationTarget;
import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationOutbox;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService implements NotificationOperations {

    private static final String EVENT_KEY = "event";
    private static final String USER_ID_KEY = "userId";

    private static final String USER_TEST_COOLDOWN_KEY_PREFIX = "ALERT:USER_TEST:";
    private static final Duration USER_TEST_COOLDOWN = Duration.ofSeconds(10);

    private final RedisAccess redisService;
    private final NotificationRecipients userNotificationQuery;
    private final List<NotificationSender> notificationSenders;
    private final NotificationChannelPolicy notificationChannelPolicy;
    private final NotificationProviderResilience notificationProviderResilience;

    SeatDeliveryAttempt attemptSeatOpening(Long userId, NotificationChannel channel, SeatNotificationOutbox outbox,
                                           String idempotencyKey) {
        NotificationRecipient user = userNotificationQuery.findById(userId).orElse(null);
        if (user == null || !notificationChannelPolicy.isChannelEnabled(user, channel)) {
            return SeatDeliveryAttempt.skipped(false);
        }
        List<NotificationTarget> targets = resolveDeliveryTargets(user, channel);
        if (targets.isEmpty()) {
            return SeatDeliveryAttempt.skipped(channel == NotificationChannel.WEB);
        }

        NotificationMessage message = createSeatOpenedMessage(outbox);
        String path = seatAlertPath(channel);
        String body = channel == NotificationChannel.DISCORD
                ? message.body() + "\n\nhttps://www.zup-zup.com" + path : message.body();
        List<SeatDeliveryAttempt.TargetFailure> failures = new ArrayList<>();
        for (NotificationTarget target : targets) {
            try {
                sendDelivery(channel, target, message.title(), body, idempotencyKey, path);
            } catch (RuntimeException exception) {
                failures.add(new SeatDeliveryAttempt.TargetFailure(target, exception));
            }
        }
        RuntimeException failure = channelFailure(channel, targets.size(), failures);
        return new SeatDeliveryAttempt(message.title(), message.body(), failures, failure, false);
    }

    private static String seatAlertPath(NotificationChannel channel) {
        return switch (channel) {
            case EMAIL -> "/notifications?seat_alert=email";
            case DISCORD -> "/notifications?seat_alert=discord";
            case WEB -> "/notifications?seat_alert=web_push";
        };
    }

    private RuntimeException channelFailure(NotificationChannel channel, int targetCount,
                                            List<SeatDeliveryAttempt.TargetFailure> failures) {
        RuntimeException firstPermanentFailure = null;
        for (var failure : failures) {
            RuntimeException error = failure.exception();
            if (NotificationFailureClassifier.isRetryable(error)) {
                return error;
            }
            if (channel == NotificationChannel.WEB && InboxWebPushNotices.isInvalidSubscription(error)) {
                continue;
            }
            if (firstPermanentFailure == null) {
                firstPermanentFailure = error;
            }
        }
        if (firstPermanentFailure == null && targetCount > 0 && failures.size() == targetCount) {
            return failures.getFirst().exception();
        }
        return firstPermanentFailure;
    }

    List<NotificationTarget> resolveDeliveryTargets(NotificationRecipient user, NotificationChannel channel) {
        return notificationChannelPolicy.resolveDeliveryTargets(user, devicesFor(user, channel), channel);
    }

    private List<NotificationDevice> devicesFor(NotificationRecipient user, NotificationChannel channel) {
        return channel == NotificationChannel.WEB
                ? userNotificationQuery.findDevicesByUserId(user.id()) : List.of();
    }

    void sendDelivery(NotificationChannel channel, NotificationTarget target, String title, String body,
                      String idempotencyKey, String path) {
        NotificationSender sender = requireSender(channel);
        String providerKey = NotificationDeliveryIdempotencyKey.providerKey(idempotencyKey);
        notificationProviderResilience.execute(channel,
                () -> sender.sendDelivery(target, title, body, providerKey, path));
    }

    @Override
    public void sendAdminTestNotification(NotificationRecipient user) {
        List<NotificationChannel> channels = notificationChannelPolicy.userEnabledChannels(user);
        if (channels.isEmpty()) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "활성화된 알림 채널이 없습니다. 설정에서 알림을 활성화해주세요.");
        }
        sendTestNotification(user, channels, true);
    }

    private boolean sendTestNotification(NotificationRecipient user, List<NotificationChannel> channels,
                                         boolean failOnMissingTarget) {
        NotificationMessage message = createTestMessage();
        boolean delivered = false;
        for (NotificationChannel channel : channels) {
            logNotificationTestSendStarted(channel, user.id());
            List<NotificationTarget> targets = notificationChannelPolicy.resolveTargets(
                    user, devicesFor(user, channel), channel);
            if (targets.isEmpty()) {
                if (failOnMissingTarget) {
                    throw new CustomException(ErrorCode.NOT_FOUND, notificationChannelPolicy.buildNoTargetMessage(channel));
                }
                continue;
            }
            NotificationSender sender = requireSender(channel);
            for (NotificationTarget target : targets) {
                notificationProviderResilience.execute(channel,
                        () -> sender.send(target, message.title(), message.body()));
            }
            delivered = true;
        }
        return delivered;
    }

    void sendUserTestNotification(NotificationRecipient user) {
        acquireUserTestCooldown(user.id());
        List<NotificationChannel> channels = notificationChannelPolicy.userEnabledChannels(user);
        boolean delivered = sendTestNotification(user, channels, false);
        if (!delivered) {
            throw new CustomException(ErrorCode.INVALID_INPUT,
                    "활성화된 알림 채널에 발송 대상이 없습니다. 설정에서 수신 대상을 확인해주세요.");
        }
        logNotificationTestRequested(user.id(), channels);
    }

    void sendOnboardingTestNotification(NotificationRecipient user, List<NotificationChannel> channels) {
        acquireUserTestCooldown(user.id());
        Map<NotificationChannel, List<NotificationTarget>> targetsByChannel = requireTestTargets(user, channels);
        NotificationMessage message = createTestMessage();

        for (var entry : targetsByChannel.entrySet()) {
            NotificationChannel channel = entry.getKey();
            logNotificationTestSendStarted(channel, user.id());
            for (NotificationTarget target : entry.getValue()) {
                sendDelivery(channel, target, message.title(), message.body(), null, "/");
            }
        }
        logNotificationTestRequested(user.id(), channels);
    }

    private Map<NotificationChannel, List<NotificationTarget>> requireTestTargets(
            NotificationRecipient user, List<NotificationChannel> channels) {
        Map<NotificationChannel, List<NotificationTarget>> targetsByChannel = new EnumMap<>(NotificationChannel.class);
        for (NotificationChannel channel : channels) {
            if (!notificationChannelPolicy.isGlobalChannelEnabled(channel) || !requireSender(channel).isConfigured()) {
                throw new CustomException(ErrorCode.INVALID_INPUT, "현재 사용할 수 없는 알림 채널입니다: " + channel);
            }
            List<NotificationTarget> targets = resolveDeliveryTargets(user, channel);
            if (targets.isEmpty()) {
                throw new CustomException(ErrorCode.INVALID_INPUT, notificationChannelPolicy.buildNoTargetMessage(channel));
            }
            targetsByChannel.put(channel, targets);
        }
        return targetsByChannel;
    }

    private NotificationSender requireSender(NotificationChannel channel) {
        return notificationSenders.stream()
                .filter(candidate -> candidate.supports(channel))
                .findFirst()
                .orElseThrow(() -> new CustomException(ErrorCode.NOT_FOUND,
                        "알림 채널 발송기가 없습니다: " + channel));
    }

    private void acquireUserTestCooldown(Long userId) {
        String cooldownKey = USER_TEST_COOLDOWN_KEY_PREFIX + userId;
        boolean acquired = redisService.setValuesIfAbsent(cooldownKey, "LOCK", USER_TEST_COOLDOWN);
        if (!acquired) {
            throw new CustomException(ErrorCode.TOO_MANY_REQUESTS,
                    "알림 테스트는 " + USER_TEST_COOLDOWN.toSeconds() + "초에 한 번만 가능합니다. 잠시 후 다시 시도해주세요.");
        }
    }

    private NotificationMessage createSeatOpenedMessage(SeatNotificationOutbox outbox) {
        String professor = StringUtils.hasText(outbox.getProfessor()) ? outbox.getProfessor() : "미지정";
        String title = String.format("[줍줍] %s (%s) 빈자리가 생겼어요!", outbox.getCourseName(), professor);
        String body = String.format("과목명: %s (%s)\\n과목코드: %s\\n현재 빈자리가 %d석 있어요.",
                outbox.getCourseName(), professor, outbox.getCourseKey(), outbox.getCurrentSeats());
        return new NotificationMessage(title, body);
    }

    private NotificationMessage createTestMessage() {
        return new NotificationMessage(
                "[줍줍] 시스템 테스트 알림",
                "줍줍 테스트 알림입니다. 수신이 정상적인지 확인해 주세요.");
    }

    private void logNotificationTestSendStarted(NotificationChannel channel, Long userId) {
        log.atDebug().addKeyValue(EVENT_KEY, "notification_test_send_started")
                .addKeyValue("channel", channel)
                .addKeyValue(USER_ID_KEY, userId)
                .log("[Notification Test] 테스트 알림 발송 시도.");
    }

    private void logNotificationTestRequested(Long userId, List<NotificationChannel> channels) {
        log.atInfo().addKeyValue(EVENT_KEY, "notification_test_requested")
                .addKeyValue(USER_ID_KEY, userId)
                .addKeyValue("channels", channels)
                .log("[User] 테스트 알림 요청.");
    }

    private record NotificationMessage(String title, String body) {
    }

}
