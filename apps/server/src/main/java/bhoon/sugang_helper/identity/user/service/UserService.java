package bhoon.sugang_helper.identity.user.service;

import bhoon.sugang_helper.identity.auth.service.SessionInvalidator;
import bhoon.sugang_helper.identity.events.UserWithdrawnEvent;
import bhoon.sugang_helper.identity.events.WebPushDisabledEvent;
import org.springframework.context.ApplicationEventPublisher;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.common.api.security.SensitiveDataRedactor;
import bhoon.sugang_helper.common.api.security.SecurityUtil;
import bhoon.sugang_helper.identity.api.notifications.NotificationRecipient;
import bhoon.sugang_helper.identity.api.notifications.OnboardingNotificationRecipients;
import bhoon.sugang_helper.identity.user.dto.command.CompleteOnboardingCommand;
import bhoon.sugang_helper.identity.user.dto.command.SendVerificationCodeCommand;
import bhoon.sugang_helper.identity.user.dto.command.UpdateSettingsCommand;
import bhoon.sugang_helper.identity.user.dto.result.UserProfileResult;
import bhoon.sugang_helper.identity.user.dto.command.VerifyEmailCommand;
import bhoon.sugang_helper.identity.user.entity.User;
import bhoon.sugang_helper.identity.user.repository.UserDeviceRepository;
import bhoon.sugang_helper.identity.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService implements OnboardingNotificationRecipients {

    private static final String EVENT_KEY = "event";
    private static final String USER_ID_KEY = "userId";

    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final UserDeviceRepository userDeviceRepository;
    private final EmailVerificationService emailVerificationService;
    private final SessionInvalidator sessionInvalidator;

    public UserProfileResult getMyProfile() {
        return UserProfileResult.from(requireCurrentUser());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public UserProfileResult updateSettings(UpdateSettingsCommand command) {
        User user = requireCurrentUserForUpdate();

        String newEmail = command.notificationEmail();
        if (newEmail != null && !newEmail.equals(user.getNotificationEmail())) {
            requireVerifiedNotificationEmail(user, newEmail);
        }

        boolean wasWebPushEnabled = user.isWebPushEnabled();
        user.updateSettings(
                newEmail,
                command.emailEnabled(),
                command.webPushEnabled(),
                command.discordEnabled());
        publishWebPushDisabledIfChanged(user, wasWebPushEnabled);
        logUserNotificationSettingsUpdated(user.getId(), command.emailEnabled(), command.webPushEnabled());
        return UserProfileResult.from(user);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void withdraw() {
        User user = requireCurrentUser();
        Long userId = user.getId();
        String email = user.getEmail();
        String notificationEmail = user.getNotificationEmail();

        user.withdraw();
        userRepository.saveAndFlush(user);
        eventPublisher.publishEvent(new UserWithdrawnEvent(userId));
        userDeviceRepository.deleteAllByUserId(userId);
        scheduleWithdrawalAuthInvalidation(userId, email, notificationEmail);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public UserProfileResult completeOnboarding(CompleteOnboardingCommand command) {
        User user = requireCurrentUserForUpdate();
        String newEmail = command.notificationEmail();

        requireVerifiedNotificationEmail(user, newEmail);

        boolean wasWebPushEnabled = user.isWebPushEnabled();
        user.completeOnboarding(
                newEmail,
                command.emailEnabled(),
                command.webPushEnabled(),
                command.discordEnabled());
        publishWebPushDisabledIfChanged(user, wasWebPushEnabled);
        logUserOnboardingCompleted(user.getId(), SensitiveDataRedactor.fingerprint(user.getEmail()));
        return UserProfileResult.from(user);
    }

    @Override
    public NotificationRecipient requireCurrentOnboardingTestRecipient(String requestedEmail) {
        User user = requireCurrentUser();
        if (user.isOnboardingCompleted()) {
            throw new CustomException(ErrorCode.FORBIDDEN, "초기 설정이 완료된 계정은 설정에서 테스트해 주세요.");
        }
        requireVerifiedNotificationEmail(user, requestedEmail);
        return UserNotificationQueryService.toRecipient(user, requestedEmail);
    }

    @Transactional
    public void sendVerificationCode(SendVerificationCodeCommand command, String clientIp) {
        User user = requireCurrentUser();
        emailVerificationService.sendCode(user.getId(), command.email(), clientIp);
    }

    @Transactional
    public void verifyEmail(VerifyEmailCommand command) {
        User user = requireCurrentUser();
        boolean verified = emailVerificationService.verifyCode(user.getId(), command.email(), command.code());
        if (!verified) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "인증 코드가 올바르지 않거나 만료되었습니다.");
        }
    }

    @Transactional
    public void linkDiscordId(String discordId) {
        User user = requireCurrentUser();
        user.linkDiscord(discordId);
        logUserDiscordLinked(user.getId(), SensitiveDataRedactor.fingerprint(discordId));
    }

    @Transactional
    public void unlinkDiscord() {
        User user = requireCurrentUser();
        user.unlinkDiscord();
        logUserDiscordUnlinked(user.getId());
    }

    private User requireCurrentUserForUpdate() {
        return userRepository.findActiveByEmailForUpdate(SecurityUtil.getCurrentUserEmail())
                .orElseThrow(() -> new CustomException(ErrorCode.USER_UNAUTHORIZED));
    }

    private void publishWebPushDisabledIfChanged(User user, boolean wasWebPushEnabled) {
        if (wasWebPushEnabled && !user.isWebPushEnabled()) {
            eventPublisher.publishEvent(new WebPushDisabledEvent(user.getId()));
        }
    }

    private User requireCurrentUser() {
        String email = SecurityUtil.getCurrentUserEmail();
        return userRepository.findByEmail(email)
                .filter(user -> !user.isDeleted())
                .orElseThrow(() -> new CustomException(ErrorCode.USER_UNAUTHORIZED));
    }

    private void scheduleWithdrawalAuthInvalidation(Long userId, String loginEmail, String notificationEmail) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                invalidateAfterWithdrawal(userId, loginEmail, notificationEmail);
            }
        });
    }

    private void invalidateAfterWithdrawal(Long userId, String loginEmail, String notificationEmail) {
        log.atInfo().addKeyValue(EVENT_KEY, "user_withdrawn").addKeyValue(USER_ID_KEY, userId)
                .log("[User] 회원 탈퇴 처리.");
        runInvalidation(userId, "sessions", () -> sessionInvalidator.invalidateAll(userId, loginEmail));
        runInvalidation(userId, "email_verification",
                () -> emailVerificationService.clearUserVerificationState(userId, loginEmail, notificationEmail));
    }

    private void runInvalidation(Long userId, String step, Runnable invalidation) {
        try {
            invalidation.run();
        } catch (RuntimeException exception) {
            log.atWarn().addKeyValue(EVENT_KEY, "user_withdrawal_cleanup_failed")
                    .addKeyValue(USER_ID_KEY, userId)
                    .addKeyValue("step", step)
                    .addKeyValue("exceptionType", exception.getClass().getSimpleName())
                    .log("[User] 회원 탈퇴 후 인증 상태 정리 실패.");
        }
    }

    private void requireVerifiedNotificationEmail(User user, String requestedEmail) {
        if (requestedEmail != null && !requestedEmail.equals(user.getEmail())
                && !emailVerificationService.isVerified(user.getId(), requestedEmail)) {
            throw new CustomException(ErrorCode.UNVERIFIED_EMAIL);
        }
    }

    private void logUserNotificationSettingsUpdated(Long userId, boolean emailEnabled, boolean webPushEnabled) {
        log.atInfo().addKeyValue(EVENT_KEY, "user_notification_settings_updated")
                .addKeyValue(USER_ID_KEY, userId)
                .addKeyValue("emailEnabled", emailEnabled)
                .addKeyValue("webPushEnabled", webPushEnabled)
                .log("[User] 알림 설정 변경.");
    }

    private void logUserOnboardingCompleted(Long userId, String emailFingerprint) {
        log.atInfo().addKeyValue(EVENT_KEY, "user_onboarding_completed")
                .addKeyValue(USER_ID_KEY, userId)
                .addKeyValue("emailFingerprint", emailFingerprint)
                .log("[User] 초기 설정 완료.");
    }

    private void logUserDiscordLinked(Long userId, String discordIdFingerprint) {
        log.atInfo().addKeyValue(EVENT_KEY, "user_discord_linked")
                .addKeyValue(USER_ID_KEY, userId)
                .addKeyValue("discordIdFingerprint", discordIdFingerprint)
                .log("[User] Discord 계정 연결.");
    }

    private void logUserDiscordUnlinked(Long userId) {
        log.atInfo().addKeyValue(EVENT_KEY, "user_discord_unlinked")
                .addKeyValue(USER_ID_KEY, userId)
                .log("[User] Discord 계정 연결 해제.");
    }

}
