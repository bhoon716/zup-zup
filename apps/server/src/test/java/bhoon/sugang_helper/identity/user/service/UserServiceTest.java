package bhoon.sugang_helper.identity.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.common.api.security.SecurityUtil;
import bhoon.sugang_helper.identity.auth.service.SessionInvalidator;
import bhoon.sugang_helper.identity.events.UserWithdrawnEvent;
import bhoon.sugang_helper.identity.events.WebPushDisabledEvent;
import bhoon.sugang_helper.identity.user.dto.command.CompleteOnboardingCommand;
import bhoon.sugang_helper.identity.user.dto.command.UpdateSettingsCommand;
import bhoon.sugang_helper.identity.user.dto.result.UserProfileResult;
import bhoon.sugang_helper.identity.user.entity.User;
import bhoon.sugang_helper.identity.user.enums.Role;
import bhoon.sugang_helper.identity.user.repository.UserDeviceRepository;
import bhoon.sugang_helper.identity.user.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final String TEST_EMAIL = "test@example.com";
    private static final String NEW_EMAIL = "new@example.com";
    private static final String TEST_NAME = "Tester";
    private static final String NAME = "Name";
    private static final String NOTIFY_EMAIL = "notify@example.com";

    @Mock
    private UserRepository userRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private UserDeviceRepository userDeviceRepository;

    @Mock
    private EmailVerificationService emailVerificationService;

    @Mock
    private SessionInvalidator sessionInvalidator;

    @InjectMocks
    private UserService userService;

    private MockedStatic<SecurityUtil> securityUtil;

    @BeforeEach
    void setUp() {
        securityUtil = mockStatic(SecurityUtil.class);
    }

    @AfterEach
    void tearDown() {
        securityUtil.close();
    }

    @Test
    @DisplayName("회원 탈퇴 시 식별자는 익명화하고 비식별 이력은 보존한다")
    void withdraw_softDeletesAndAnonymizesAccount() {

        User user = User.builder()
                .id(1L)
                .email(TEST_EMAIL)
                .name(NAME)
                .notificationEmail(NOTIFY_EMAIL)
                .emailEnabled(true)
                .webPushEnabled(true)
                .discordEnabled(true)
                .discordId("discord-id")
                .role(Role.USER)
                .build();
        securityUtil.when(SecurityUtil::getCurrentUserEmail).thenReturn(TEST_EMAIL);
        when(userRepository.findByEmail(TEST_EMAIL)).thenReturn(Optional.of(user));


        TransactionSynchronizationManager.initSynchronization();
        try {
            userService.withdraw();
            verifyNoInteractions(sessionInvalidator, emailVerificationService);
            assertThat(TransactionSynchronizationManager.getSynchronizations()).singleElement()
                    .satisfies(TransactionSynchronization::afterCommit);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        assertThat(user.isDeleted()).isTrue();
        assertThat(user.getEmail()).isEqualTo("deleted-1@deleted.invalid");
        assertThat(user.getName()).isEqualTo("탈퇴한 사용자");
        assertThat(user.getNotificationEmail()).isNull();
        assertThat(user.getDiscordId()).isNull();
        assertThat(user.hasEnabledNotificationChannels()).isFalse();
        var withdrawalOrder = inOrder(userRepository, eventPublisher, userDeviceRepository, sessionInvalidator,
                emailVerificationService);
        withdrawalOrder.verify(userRepository).saveAndFlush(user);
        withdrawalOrder.verify(eventPublisher).publishEvent(new UserWithdrawnEvent(1L));
        withdrawalOrder.verify(userDeviceRepository).deleteAllByUserId(1L);
        withdrawalOrder.verify(sessionInvalidator).invalidateAll(1L, TEST_EMAIL);
        withdrawalOrder.verify(emailVerificationService).clearUserVerificationState(1L, TEST_EMAIL, NOTIFY_EMAIL);
        verify(userRepository, never()).delete(user);
    }

    @Test
    @DisplayName("동시 수정 충돌이면 외부 인증 폐기 전에 탈퇴를 중단한다")
    void withdraw_optimisticLockConflictStopsBeforeExternalRevocation() {

        User user = User.builder()
                .id(1L)
                .email(TEST_EMAIL)
                .name(NAME)
                .role(Role.USER)
                .build();
        securityUtil.when(SecurityUtil::getCurrentUserEmail).thenReturn(TEST_EMAIL);
        when(userRepository.findByEmail(TEST_EMAIL)).thenReturn(Optional.of(user));
        when(userRepository.saveAndFlush(user))
                .thenThrow(new ObjectOptimisticLockingFailureException(User.class, 1L));

        assertThatThrownBy(userService::withdraw)
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);

        verifyNoInteractions(sessionInvalidator, emailVerificationService, eventPublisher, userDeviceRepository);
    }

    @Test
    @DisplayName("사용자 정보를 찾을 수 없으면 예외를 발생시킨다")
    void getMyProfile_UserNotFound_ThrowsException() {

        securityUtil.when(SecurityUtil::getCurrentUserEmail).thenReturn(TEST_EMAIL);
        when(userRepository.findByEmail(TEST_EMAIL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getMyProfile())
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.USER_UNAUTHORIZED);
    }

    @Test
    @DisplayName("사용자 설정을 정상적으로 업데이트한다 (디스코드 포함)")
    void updateSettings() {

        User user = User.builder()
                .id(1L)
                .email(TEST_EMAIL)
                .name(TEST_NAME)
                .role(Role.USER)
                .build();

        UpdateSettingsCommand request = new UpdateSettingsCommand(
                NEW_EMAIL, true, true, true);

        securityUtil.when(SecurityUtil::getCurrentUserEmail).thenReturn(TEST_EMAIL);
        when(userRepository.findActiveByEmailForUpdate(TEST_EMAIL)).thenReturn(Optional.of(user));
        when(emailVerificationService.isVerified(1L, NEW_EMAIL)).thenReturn(true);


        UserProfileResult result = userService.updateSettings(request);

        assertThat(result.notificationEmail()).isEqualTo(NEW_EMAIL);
        assertThat(result.emailEnabled()).isTrue();
        assertThat(result.discordEnabled()).isTrue();
        assertThat(user.getNotificationEmail()).isEqualTo(NEW_EMAIL);
        assertThat(user.isDiscordEnabled()).isTrue();
        verifyNoInteractions(eventPublisher);
    }

    @Test
    @DisplayName("웹 푸시를 끄고 같은 설정을 다시 저장하면 비활성화 이벤트는 한 번만 발행된다")
    void publishesOnlyWhenWebPushBecomesDisabled() {
        User user = User.builder().id(1L).email(TEST_EMAIL).role(Role.USER).webPushEnabled(true).build();
        securityUtil.when(SecurityUtil::getCurrentUserEmail).thenReturn(TEST_EMAIL);
        when(userRepository.findActiveByEmailForUpdate(TEST_EMAIL)).thenReturn(Optional.of(user));
        UpdateSettingsCommand command = new UpdateSettingsCommand(TEST_EMAIL, true, false, false);

        userService.updateSettings(command);
        userService.updateSettings(command);

        verify(eventPublisher).publishEvent(new WebPushDisabledEvent(1L));
    }

    @Test
    @DisplayName("온보딩 완료 시 기존 웹 푸시를 끄면 비활성화 이벤트를 발행한다")
    void publishesWhenOnboardingDisablesWebPush() {
        User user = User.builder().id(1L).email(TEST_EMAIL).role(Role.USER).webPushEnabled(true).build();
        securityUtil.when(SecurityUtil::getCurrentUserEmail).thenReturn(TEST_EMAIL);
        when(userRepository.findActiveByEmailForUpdate(TEST_EMAIL)).thenReturn(Optional.of(user));

        userService.completeOnboarding(new CompleteOnboardingCommand(TEST_EMAIL, true, false, false));

        verify(eventPublisher).publishEvent(new WebPushDisabledEvent(1L));
    }

    @Test
    @DisplayName("온보딩을 정상적으로 완료한다")
    void completeOnboarding() {

        User user = User.builder()
                .id(1L)
                .email(TEST_EMAIL)
                .name(TEST_NAME)
                .role(Role.USER)
                .onboardingCompleted(false)
                .build();

        CompleteOnboardingCommand request = new CompleteOnboardingCommand(
                "notify@example.com", true, true, false);

        securityUtil.when(SecurityUtil::getCurrentUserEmail).thenReturn(TEST_EMAIL);
        when(userRepository.findActiveByEmailForUpdate(TEST_EMAIL)).thenReturn(Optional.of(user));
        when(emailVerificationService.isVerified(1L, NOTIFY_EMAIL)).thenReturn(true);


        UserProfileResult result = userService.completeOnboarding(request);

        assertThat(result.onboardingCompleted()).isTrue();
        assertThat(user.isOnboardingCompleted()).isTrue();
        assertThat(user.getNotificationEmail()).isEqualTo(NOTIFY_EMAIL);
    }

    @Test
    @DisplayName("온보딩 테스트는 본인 인증을 받은 이메일과 연결한 디스코드를 사용하고 설정을 저장하지 않는다")
    void resolvesVerifiedDraftRecipientWithoutSavingSettings() {

        String discordId = "linked-discord";
        User user = User.builder().id(1L).email(TEST_EMAIL).notificationEmail(NOTIFY_EMAIL)
                .discordId(discordId).build();
        securityUtil.when(SecurityUtil::getCurrentUserEmail).thenReturn(TEST_EMAIL);
        when(userRepository.findByEmail(TEST_EMAIL)).thenReturn(Optional.of(user));
        when(emailVerificationService.isVerified(1L, NEW_EMAIL)).thenReturn(true);


        var recipient = userService.requireCurrentOnboardingTestRecipient(NEW_EMAIL);

        assertThat(recipient.id()).isEqualTo(1L);
        assertThat(recipient.notificationEmail()).isEqualTo(NEW_EMAIL);
        assertThat(recipient.discordId()).isEqualTo(discordId);
        assertThat(user.getNotificationEmail()).isEqualTo(NOTIFY_EMAIL);
        assertThat(user.hasEnabledNotificationChannels()).isFalse();
        assertThat(user.isOnboardingCompleted()).isFalse();
        verify(userRepository, never()).save(ArgumentMatchers.any());
    }

    @Test
    @DisplayName("온보딩 테스트는 로그인 이메일을 허용하고 검증되지 않은 이메일을 거부한다")
    void acceptsLoginEmailAndRejectsUnverifiedDraftEmail() {

        User user = User.builder().id(1L).email(TEST_EMAIL).notificationEmail(NOTIFY_EMAIL).build();
        securityUtil.when(SecurityUtil::getCurrentUserEmail).thenReturn(TEST_EMAIL);
        when(userRepository.findByEmail(TEST_EMAIL)).thenReturn(Optional.of(user));

        assertThat(userService.requireCurrentOnboardingTestRecipient(TEST_EMAIL).notificationEmail())
                .isEqualTo(TEST_EMAIL);
        verify(emailVerificationService, never()).isVerified(1L, TEST_EMAIL);
        assertThatThrownBy(() -> userService.requireCurrentOnboardingTestRecipient(NOTIFY_EMAIL))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.UNVERIFIED_EMAIL);
    }

    @Test
    @DisplayName("온보딩을 완료한 계정은 온보딩 테스트 알림을 보낼 수 없다")
    void rejectsDraftTestAfterCompletingOnboarding() {

        User user = User.builder().id(1L).email(TEST_EMAIL).onboardingCompleted(true).build();
        securityUtil.when(SecurityUtil::getCurrentUserEmail).thenReturn(TEST_EMAIL);
        when(userRepository.findByEmail(TEST_EMAIL)).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> userService.requireCurrentOnboardingTestRecipient(TEST_EMAIL))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.FORBIDDEN);
    }

}
