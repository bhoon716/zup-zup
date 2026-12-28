package bhoon.sugang_helper.seatalert.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.common.api.notifications.NotificationProperties;
import bhoon.sugang_helper.common.redis.RedisService;
import bhoon.sugang_helper.identity.api.notifications.NotificationDevice;
import bhoon.sugang_helper.identity.api.notifications.NotificationRecipient;
import bhoon.sugang_helper.identity.user.entity.User;
import bhoon.sugang_helper.identity.user.entity.UserDevice;
import bhoon.sugang_helper.identity.user.enums.Role;
import bhoon.sugang_helper.identity.user.service.UserNotificationQueryService;
import bhoon.sugang_helper.seatalert.api.NotificationChannel;
import bhoon.sugang_helper.seatalert.notification.client.NotificationProviderResilience;
import bhoon.sugang_helper.seatalert.notification.client.NotificationSender;
import bhoon.sugang_helper.seatalert.notification.dto.provider.NotificationTarget;
import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationOutbox;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings("PMD.AvoidDuplicateLiterals")
class NotificationServiceTest {

    private static final String EMAIL = "test@example.com";
    private static final String COURSE_KEY = "12345-01";
    private static final String COURSE_NAME = "Test Course";
    private static final String PROFESSOR = "Test Professor";
    private static final String DEVICE_TOKEN = "token";

    @Mock
    private RedisService redisService;

    @Mock
    private UserNotificationQueryService userNotificationQuery;

    @Mock
    private NotificationSender notificationSender;

    @Mock
    private NotificationProviderResilience notificationProviderResilience;

    private NotificationService notificationService;
    private Map<Long, NotificationRecipient> recipients;
    private Map<Long, List<NotificationDevice>> devicesByUser;

    @BeforeEach
    void setUp() {
        recipients = new HashMap<>();
        devicesByUser = new HashMap<>();
        lenient().when(userNotificationQuery.findById(anyLong()))
                .thenAnswer(invocation -> Optional.ofNullable(recipients.get(invocation.getArgument(0))));
        lenient().when(userNotificationQuery.findDevicesByUserId(anyLong()))
                .thenAnswer(invocation -> devicesByUser.getOrDefault(invocation.getArgument(0), List.of()));

        NotificationProperties props = new NotificationProperties(true, true, true);
        NotificationChannelPolicy notificationChannelPolicy = new NotificationChannelPolicy(props);
        notificationService = new NotificationService(redisService, userNotificationQuery,
                List.of(notificationSender), notificationChannelPolicy,
                notificationProviderResilience);
        lenient().doAnswer(invocation -> {
            ((Runnable) invocation.getArgument(1)).run();
            return null;
        }).when(notificationProviderResilience).execute(any(), any());
    }

    @Test
    @DisplayName("관리자 테스트는 활성화한 채널이 없으면 발송하지 않는다")
    void rejectsEmptyAdminChannels() {
        NotificationRecipient user = new NotificationRecipient(1L, false, EMAIL, null, false, false, false, null);

        assertThatThrownBy(() -> notificationService.sendAdminTestNotification(user))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_INPUT);
    }

    @Test
    @DisplayName("이메일 발송기가 없으면 테스트 성공으로 처리하지 않고 기기도 조회하지 않는다")
    void rejectsMissingSender() {
        NotificationRecipient user = new NotificationRecipient(1L, false, EMAIL, null, true, false, false, null);

        assertThatThrownBy(() -> notificationService.sendAdminTestNotification(user))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.NOT_FOUND);
        verify(userNotificationQuery, never()).findDevicesByUserId(anyLong());
    }

    @Test
    @DisplayName("관리자 테스트 알림 발송 - 이메일")
    void sendTestNotification_Email() {

        User user = User.builder()
                .id(1L)
                .email(EMAIL).emailEnabled(true)
                .build();
        addRecipient(user);

        given(notificationSender.supports(NotificationChannel.EMAIL)).willReturn(true);


        notificationService.sendAdminTestNotification(recipients.get(user.getId()));


        verify(notificationSender, times(1)).send(any(NotificationTarget.class), anyString(), anyString());
    }

    @Test
    @DisplayName("사용자 테스트 알림 발송 - 쿨타임 획득 시 정상 발송")
    void sendUserTestNotification_Success() {

        User user = User.builder()
                .id(1L)
                .email(EMAIL)
                .emailEnabled(true)
                .webPushEnabled(true)
                .build();
        addRecipient(user);
        when(redisService.setValuesIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        given(notificationSender.supports(NotificationChannel.EMAIL)).willReturn(true);


        notificationService.sendUserTestNotification(recipients.get(user.getId()));


        verify(notificationSender, times(1)).send(any(NotificationTarget.class), anyString(), anyString());
    }

    @Test
    @DisplayName("사용자 테스트 알림 - 대상 없는 활성 채널은 건너뛰고 다른 채널은 발송한다")
    void sendUserTestNotification_SkipsChannelWithoutTarget() {

        User user = User.builder()
                .id(1L)
                .email(EMAIL)
                .emailEnabled(true)
                .webPushEnabled(true)
                .build();
        addRecipient(user);
        when(redisService.setValuesIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        given(notificationSender.supports(NotificationChannel.EMAIL)).willReturn(true);


        notificationService.sendUserTestNotification(recipients.get(user.getId()));


        verify(notificationSender, times(1)).send(any(NotificationTarget.class), anyString(), anyString());
        verify(redisService, never()).deleteValues(anyString());
    }

    @Test
    @DisplayName("사용자 테스트 알림 - 모든 활성 채널에 대상이 없으면 입력 오류를 반환한다")
    void sendUserTestNotification_FailsWhenNoTargetExists() {

        User user = User.builder()
                .id(1L)
                .email(EMAIL)
                .webPushEnabled(true)
                .build();
        addRecipient(user);
        when(redisService.setValuesIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);


        assertThatThrownBy(() -> notificationService.sendUserTestNotification(recipients.get(user.getId())))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_INPUT);
        verify(redisService, never()).deleteValues(anyString());
    }

    @Test
    @DisplayName("사용자 테스트 알림의 제공자 실패 후에도 요청 제한을 유지한다")
    void sendUserTestNotification_KeepsCooldownOnProviderFailure() {

        User user = User.builder().id(1L).email(EMAIL).emailEnabled(true).build();
        addRecipient(user);
        given(redisService.setValuesIfAbsent(anyString(), anyString(), any(Duration.class))).willReturn(true, false);
        given(notificationSender.supports(NotificationChannel.EMAIL)).willReturn(true);
        RuntimeException failure = new RuntimeException("provider unavailable");
        doThrow(failure).when(notificationSender).send(any(), anyString(), anyString());


        assertThatThrownBy(() -> notificationService.sendUserTestNotification(recipients.get(user.getId()))).isSameAs(failure);
        verify(redisService, never()).deleteValues(anyString());
        assertThatThrownBy(() -> notificationService.sendUserTestNotification(recipients.get(user.getId())))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.TOO_MANY_REQUESTS);
        verify(notificationSender).send(any(), anyString(), anyString());
    }

    @Test
    @DisplayName("사용자 테스트 알림 발송 - 쿨타임 중이면 예외 발생")
    void sendUserTestNotification_Cooldown() {

        User user = User.builder()
                .id(1L)
                .email(EMAIL)
                .build();
        addRecipient(user);
        when(redisService.setValuesIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(false);


        assertThatThrownBy(() -> notificationService.sendUserTestNotification(recipients.get(user.getId())))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.TOO_MANY_REQUESTS);
    }

    @Test
    @DisplayName("온보딩 테스트는 설정에 저장하지 않은 채널로 본인의 발송 대상만 사용한다")
    void sendsToOnlyTheDraftRecipientAndTheirRegisteredDevice() {

        String draftEmail = "draft@example.com";
        String discordId = "linked-discord";
        User user = User.builder().id(1L).email(EMAIL).notificationEmail(draftEmail).discordId(discordId).build();
        addRecipient(user);
        addDevice(UserDevice.builder().userId(1L).token(DEVICE_TOKEN).p256dh("p256").auth("auth").build());
        addDevice(UserDevice.builder().userId(2L).token("other-token").p256dh("p256").auth("auth").build());
        given(redisService.setValuesIfAbsent(anyString(), anyString(), any(Duration.class))).willReturn(true);
        given(notificationSender.supports(any(NotificationChannel.class))).willReturn(true);
        given(notificationSender.isConfigured()).willReturn(true);


        notificationService.sendOnboardingTestNotification(recipients.get(user.getId()),
                List.of(NotificationChannel.EMAIL, NotificationChannel.WEB, NotificationChannel.DISCORD));


        for (String target : List.of(draftEmail, DEVICE_TOKEN, discordId)) {
            verify(notificationSender).sendDelivery(
                    argThat(value -> value.getRecipient().equals(target)),
                    anyString(), anyString(), eq(null), eq("/"));
        }
        verify(notificationSender, times(3)).sendDelivery(any(), anyString(), anyString(), eq(null), eq("/"));
    }

    @Test
    @DisplayName("선택한 디스코드가 연동되지 않았으면 온보딩 테스트는 이메일도 발송하지 않는다")
    void rejectsUnavailableDraftTargetBeforeDispatchingOtherChannels() {

        User user = User.builder().id(1L).email(EMAIL).build();
        addRecipient(user);
        given(redisService.setValuesIfAbsent(anyString(), anyString(), any(Duration.class))).willReturn(true);
        given(notificationSender.supports(any(NotificationChannel.class))).willReturn(true);
        given(notificationSender.isConfigured()).willReturn(true);


        assertThatThrownBy(() -> notificationService.sendOnboardingTestNotification(recipients.get(user.getId()),
                List.of(NotificationChannel.EMAIL, NotificationChannel.DISCORD)))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_INPUT);
        verify(notificationSender, never()).sendDelivery(any(), anyString(), anyString(), any(), anyString());
    }

    @Test
    @DisplayName("발송기가 설정되지 않은 채널은 온보딩 테스트 성공으로 처리하지 않는다")
    void rejectsUnconfiguredSender() {

        User user = User.builder().id(1L).email(EMAIL).discordId("linked-discord").build();
        addRecipient(user);
        given(redisService.setValuesIfAbsent(anyString(), anyString(), any(Duration.class))).willReturn(true);
        given(notificationSender.supports(NotificationChannel.DISCORD)).willReturn(true);
        given(notificationSender.isConfigured()).willReturn(false);


        assertThatThrownBy(() -> notificationService.sendOnboardingTestNotification(recipients.get(user.getId()),
                List.of(NotificationChannel.DISCORD)))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_INPUT);
        verify(notificationSender, never()).sendDelivery(any(), anyString(), anyString(), any(), anyString());
    }

    @Test
    @DisplayName("온보딩 테스트와 저장된 설정 테스트는 계정별 요청 제한을 공유한다")
    void sharesCooldownBetweenDraftAndSavedSettingsTests() {

        User user = User.builder().id(1L).email(EMAIL).emailEnabled(true).build();
        addRecipient(user);
        Set<String> acquiredKeys = new HashSet<>();
        given(redisService.setValuesIfAbsent(anyString(), anyString(), any(Duration.class)))
                .willAnswer(invocation -> acquiredKeys.add(invocation.getArgument(0)));
        given(notificationSender.supports(NotificationChannel.EMAIL)).willReturn(true);
        given(notificationSender.isConfigured()).willReturn(true);


        notificationService.sendOnboardingTestNotification(
                recipients.get(user.getId()), List.of(NotificationChannel.EMAIL));


        assertThatThrownBy(() -> notificationService.sendUserTestNotification(recipients.get(user.getId())))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.TOO_MANY_REQUESTS);
        verify(notificationSender, never()).send(any(), anyString(), anyString());
    }

    @Test
    @DisplayName("관리자 테스트 알림 발송 - 웹 푸시")
    void sendTestNotification_Push() {

        User user = User.builder().id(1L).email(EMAIL).webPushEnabled(true).build();
        UserDevice device = UserDevice.builder().userId(1L).token(DEVICE_TOKEN)
                .p256dh("p256").auth("auth").build();
        addRecipient(user);
        addDevice(device);

        given(notificationSender.supports(NotificationChannel.WEB)).willReturn(true);


        notificationService.sendAdminTestNotification(recipients.get(user.getId()));


        verify(notificationSender, times(1)).send(any(NotificationTarget.class), anyString(), anyString());
    }

    @Test
    @DisplayName("관리자 테스트 알림 발송 - 기기 미등록 시 예외 발생")
    void sendTestNotification_Push_NoDevice() {

        User user = User.builder().id(1L).email(EMAIL).webPushEnabled(true).build();
        addRecipient(user);


        assertThatThrownBy(
                () -> notificationService.sendAdminTestNotification(recipients.get(user.getId())))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.NOT_FOUND)
                .extracting("detail")
                .asString()
                .contains("등록된 웹 푸시 기기가 없습니다");
    }

    @Test
    @DisplayName("관리자 테스트 알림 발송 - 디스코드")
    void sendTestNotification_Discord() {

        User user = User.builder()
                .id(1L)
                .email(EMAIL).discordEnabled(true)
                .discordId("discord-id")
                .build();
        addRecipient(user);

        given(notificationSender.supports(NotificationChannel.DISCORD)).willReturn(true);


        notificationService.sendAdminTestNotification(recipients.get(user.getId()));


        verify(notificationSender, times(1)).send(any(NotificationTarget.class), anyString(), anyString());
    }

    @Test
    @DisplayName("관리자 테스트 알림 발송 - 디스코드 미연동 시 예외 발생")
    void sendTestNotification_Discord_NotLinked() {

        User user = User.builder()
                .id(1L)
                .email(EMAIL).discordEnabled(true)
                .discordId(null)
                .build();
        addRecipient(user);


        assertThatThrownBy(() -> notificationService.sendAdminTestNotification(recipients.get(user.getId())))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.NOT_FOUND)
                .extracting("detail")
                .asString()
                .contains("디스코드 연동 정보가 없습니다");
    }

    @Test
    @DisplayName("세 채널 모두에 빈자리 알림 문구와 발송 중복 방지 키를 전달한다")
    void deliversSeatOpeningMessageWithProviderSafeIdempotencyKey() {

        String canonicalKey = "d35e8a1f-3135-4f9b-92b3-635f0c9ea641";
        User user = User.builder()
                .id(1L)
                .email(EMAIL)
                .role(Role.USER)
                .emailEnabled(true)
                .webPushEnabled(true)
                .discordEnabled(true)
                .discordId("discord-id")
                .build();
        addRecipient(user);
        addDevice(UserDevice.builder().userId(1L)
                .token("web-endpoint").p256dh("p256").auth("auth").build());
        SeatNotificationOutbox outbox = SeatNotificationOutbox.builder()
                .courseKey(COURSE_KEY)
                .courseName(COURSE_NAME)
                .professor(PROFESSOR)
                .previousSeats(0)
                .currentSeats(1)
                .build();
        for (NotificationChannel channel : NotificationChannel.values()) {
            given(notificationSender.supports(channel)).willReturn(true);
        }


        for (NotificationChannel channel : NotificationChannel.values()) {
            notificationService.attemptSeatOpening(1L, channel, outbox, canonicalKey);
        }


        verify(notificationSender, times(3)).sendDelivery(any(NotificationTarget.class),
                eq("[줍줍] Test Course (Test Professor) 빈자리가 생겼어요!"),
                eq("과목명: Test Course (Test Professor)\\n과목코드: 12345-01\\n현재 빈자리가 1석 있어요."),
                eq(NotificationDeliveryIdempotencyKey.providerKey(canonicalKey)), eq("/"));
    }

    @Test
    @DisplayName("한 기기의 구독이 만료돼도 다른 기기에 도착한 웹 푸시는 성공으로 기록한다")
    void succeedsWhenOnlyExpiredDevicesFail() {
        prepareWebDevices();
        CustomException expired = new CustomException(ErrorCode.WEB_PUSH_INVALID_SUBSCRIPTION);
        doThrow(expired).doNothing().when(notificationSender)
                .sendDelivery(any(), anyString(), anyString(), anyString(), eq("/"));

        var result = sendWebAlert();

        assertThat(result.sent()).isTrue();
        assertThat(result.failures()).singleElement().satisfies(failure ->
                assertThat(failure.exception()).isSameAs(expired));
    }

    @Test
    @DisplayName("모든 기기의 구독이 만료되면 발송 성공으로 기록하지 않는다")
    void failsWhenAllDevicesHaveExpired() {
        prepareWebDevices();
        CustomException expired = new CustomException(ErrorCode.WEB_PUSH_INVALID_SUBSCRIPTION);
        doThrow(expired).when(notificationSender)
                .sendDelivery(any(), anyString(), anyString(), anyString(), eq("/"));

        var result = sendWebAlert();

        assertThat(result.sent()).isFalse();
        assertThat(result.channelFailure()).isSameAs(expired);
        assertThat(result.failures()).hasSize(2);
    }

    @Test
    @DisplayName("여러 기기가 실패하면 일시적 오류를 기준으로 채널을 재시도한다")
    void prioritizesRetryableFailure() {
        prepareWebDevices();
        RuntimeException temporary = new RuntimeException("일시적 장애");
        doThrow(new CustomException(ErrorCode.WEB_PUSH_MISSING_KEYS), temporary).when(notificationSender)
                .sendDelivery(any(), anyString(), anyString(), anyString(), eq("/"));

        var result = sendWebAlert();

        assertThat(result.channelFailure()).isSameAs(temporary);
        assertThat(result.failures()).hasSize(2);
    }

    private void prepareWebDevices() {
        addRecipient(User.builder().id(1L).email(EMAIL).webPushEnabled(true).build());
        for (String token : List.of("first", "second")) {
            addDevice(UserDevice.builder().userId(1L).token(token).p256dh("p256").auth("auth").build());
        }
        given(notificationSender.supports(NotificationChannel.WEB)).willReturn(true);
    }

    private SeatDeliveryAttempt sendWebAlert() {
        SeatNotificationOutbox outbox = SeatNotificationOutbox.builder()
                .courseKey(COURSE_KEY).courseName(COURSE_NAME).currentSeats(1).previousSeats(0).build();
        return notificationService.attemptSeatOpening(1L, NotificationChannel.WEB, outbox, "key");
    }

    private void addRecipient(User user) {
        recipients.put(user.getId(), new NotificationRecipient(
                user.getId(),
                user.isDeleted(),
                user.getEmail(),
                user.getNotificationEmail(),
                user.isEmailEnabled(),
                user.isWebPushEnabled(),
                user.isDiscordEnabled(),
                user.getDiscordId()));
    }

    private void addDevice(UserDevice device) {
        devicesByUser.computeIfAbsent(device.getUserId(), ignored -> new ArrayList<>())
                .add(new NotificationDevice(1L, device.getUserId(), device.getToken(),
                        device.getP256dh(), device.getAuth(), device.getAlias()));
    }
}
